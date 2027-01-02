#ifdef _WIN32

#include "vulkan/dxgi_presenter.h"

#include "core/error.h"
#include "core/log.h"
#include "core/prof.h"
#include "frame_delays.h"
#include "frame_pacer.h"
#include "refresh_clock.h"
#include "vulkan/device.h"

#include <windows.h>
#include <d3d12.h>
#include <dxgi1_6.h>
#include <wrl/client.h>
#include <vulkan/vulkan_win32.h>

#include <array>
#include <atomic>
#include <chrono>
#include <cmath>
#include <condition_variable>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <deque>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

using Microsoft::WRL::ComPtr;

namespace at {
    // a frame drawn straight into a back buffer has to wait until that buffer has left the screen, which is
    // BUFFER_COUNT - 1 presents back
    // with three frames in flight, six buffers mean that present is always long done (2,300 FPS with 3 buffers, 2,750
    // to 2,900 with 5 or more)
    // ASTATINE_DXGI_BUFFERS (2 to 8) changes it, to measure
    static u32 BUFFER_COUNT = 6;
    static constexpr u32 MAX_LATENCY = 2;
    // without vsync, the copies into the back buffers given to the GPU but not made yet
    // more would only wait in line, and every one of them is an older picture on the screen
    // ASTATINE_DXGI_COPIES (1 to 5) changes it, to measure
    static u32 MAX_COPIES = 2;

    static void hr(HRESULT result, const char *action) {
        if (FAILED(result)) {
            char code[16];
            std::snprintf(code, sizeof(code), "0x%08lX", static_cast<unsigned long>(result));
            fail(std::string(action) + " failed with HRESULT " + code);
        }
    }

    // Vulkan timestamps stop before presentation
    // time the D3D12 copy and its transitions on the direct queue when profiling, with one timestamp pair per back
    // buffer
    struct CopyTiming {
        ComPtr<ID3D12QueryHeap> heap;
        ComPtr<ID3D12Resource> readback;
        const u64 *times = nullptr;
        u64 frequency = 0;
        u64 ticks = 0;
        u32 samples = 0;

        bool initialize(ID3D12Device *device, ID3D12CommandQueue *queue) {
            if (FAILED(queue->GetTimestampFrequency(&frequency)) || !frequency) return false;
            D3D12_QUERY_HEAP_DESC queries{};
            queries.Type = D3D12_QUERY_HEAP_TYPE_TIMESTAMP;
            queries.Count = 2 * BUFFER_COUNT;
            if (FAILED(device->CreateQueryHeap(&queries, IID_PPV_ARGS(&heap)))) return false;
            D3D12_HEAP_PROPERTIES props{.Type = D3D12_HEAP_TYPE_READBACK};
            D3D12_RESOURCE_DESC desc{};
            desc.Dimension = D3D12_RESOURCE_DIMENSION_BUFFER;
            desc.Width = queries.Count * sizeof(u64);
            desc.Height = 1;
            desc.DepthOrArraySize = 1;
            desc.MipLevels = 1;
            desc.SampleDesc.Count = 1;
            desc.Layout = D3D12_TEXTURE_LAYOUT_ROW_MAJOR;
            if (FAILED(device->CreateCommittedResource(&props, D3D12_HEAP_FLAG_NONE, &desc,
                                                       D3D12_RESOURCE_STATE_COPY_DEST, nullptr,
                                                       IID_PPV_ARGS(&readback)))) return false;
            void *data = nullptr;
            if (FAILED(readback->Map(0, nullptr, &data))) return false;
            times = static_cast<const u64 *>(data);
            return true;
        }

        ~CopyTiming() {
            if (times) {
                D3D12_RANGE noWrites{};
                readback->Unmap(0, &noWrites);
            }
        }
    };

    struct DxgiPresenter::State {
        HWND window = nullptr;
        ComPtr<IDXGIFactory4> factory;
        ComPtr<ID3D12Device> d3d;
        ComPtr<ID3D12CommandQueue> queue;
        ComPtr<IDXGISwapChain3> swapchain;
        HANDLE idleEvent = nullptr;
        HANDLE renderedEvent = nullptr;
        HANDLE freeEvent = nullptr;
        HANDLE copiedEvent = nullptr;
        std::atomic<bool> cpuWait{true};
        HANDLE waitable = nullptr;
        bool tearing = false;
        bool tearingAllowed = false;
        std::atomic<bool> vsync{true};
        UINT flags = 0;

        ComPtr<ID3D12Fence> renderedFence;
        ComPtr<ID3D12Fence> copiedFence;
        VkSemaphore rendered = VK_NULL_HANDLE;
        VkSemaphore copied = VK_NULL_HANDLE;
        u64 renderedValue = 0;
        u64 copiedValue = 0;
        u64 reclaimedValue = 0;

        struct Copy {
            ComPtr<ID3D12CommandAllocator> allocator;
            ComPtr<ID3D12GraphicsCommandList> list;
        };

        struct Buffer {
            ComPtr<ID3D12Resource> back;
            ComPtr<ID3D12Resource> shared;
            // from `shared` into each back buffer, created and used by the present thread
            std::vector<Copy> copies;
            VkDeviceMemory memory = VK_NULL_HANDLE;
            u64 copiedAt = 0;
            u64 renderedAt = 0;
            // only accessed by the present thread
            u64 measuredAt = 0;
        };

        std::vector<Buffer> buffers;
        CopyTiming copyTiming;

        // per image, the `copied` value of its frame if that was dropped
        std::array<std::atomic<u64>, 8> dropped{};
        // the `copied` values of the last copies given to the GPU, only used by the present thread
        std::array<u64, 8> queued{};
        u32 queuedNext = 0;

        // frames on their way to the screen, oldest first
        // with vsync one may wait while another is presented, and a third makes the render thread wait
        // without it nothing waits: once the GPU has drawn a frame, the ones before it are dropped unless their copy
        // has begun (see dropOlder)
        // whatever holds up the copies or Present, the game keeps going and the newest picture is shown next
        struct Job {
            u32 index = 0;
            u64 rendered = 0;
            u64 copied = 0;
            bool vsync = false;
            // drawn too soon after the last one, so only shown if no other follows until then
            u64 due = 0;
        };

        bool threaded = true;
        bool alwaysWait = false;
        // and no D3D12 work at all, only the Present
        bool wantDirect = true;
        bool direct = false;
        bool samplingFailed = false;
        u64 spent[4] = {};
        u32 timed = 0;
        std::thread thread;
        std::mutex mutex;
        // to the present thread: a job or stop
        std::condition_variable wake;
        // to the render thread: the job was taken, or the thread is idle
        std::condition_variable done;
        std::deque<Job> jobs;
        // only used by the render thread: when the next picture is due, and the last two frames to be shown (see
        // takeTurns)
        // a game that draws faster than 480 FPS does not show every frame, but at least two in each refresh of the
        // screen
        // every picture shown costs the GPU a copy and a switch between two programs' work, so more would only lower
        // the FPS
        // in nanoseconds
        u64 refresh = 16'666'667;
        u64 heldUntil = 0;
        u64 nextShow = 0;
        struct Shown {
            u32 index = 0;
            u64 copied = 0;
            // when the game was done with it, or 0 once its copy is known to be made
            u64 made = 0;
        } shown, shownBefore;
        // how long a frame takes from there until it is copied, on average
        double untilCopied = 1'000'000;
        // the time between two frames, on average
        double frameTime = 16'666'667;
        u64 lastFrame = 0;
        std::unique_ptr<RefreshClock> clock;
        // the render thread waits for all of them
        bool draining = false;
        bool busy = false;
        bool stop = false;
        std::string error;
        std::atomic<bool> failed{false};
        // the back buffer the next frame goes to
        // a flip swapchain hands them out in order, so the render thread does not have to wait for the Present before
        // it
        u32 nextIndex = 0;

        bool isDropped(u32 index) const {
            const u64 copiedAt = buffers[index].copiedAt;
            return copiedAt && dropped[index].load(std::memory_order_acquire) == copiedAt;
        }

        PFN_vkGetMemoryWin32HandlePropertiesKHR getMemoryWin32HandleProperties = nullptr;
        PFN_vkImportSemaphoreWin32HandleKHR importSemaphoreWin32Handle = nullptr;
    };

    static VkSemaphore importFence(const Device &device, DxgiPresenter::State &state, ID3D12Fence *fence) {
        HANDLE handle = nullptr;
        hr(state.d3d->CreateSharedHandle(fence, nullptr, GENERIC_ALL, nullptr, &handle), "CreateSharedHandle");
        VkSemaphoreTypeCreateInfoKHR type{.sType = VK_STRUCTURE_TYPE_SEMAPHORE_TYPE_CREATE_INFO_KHR};
        type.semaphoreType = VK_SEMAPHORE_TYPE_TIMELINE_KHR;
        VkSemaphoreCreateInfo info{.sType = VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO, .pNext = &type};
        VkSemaphore semaphore = VK_NULL_HANDLE;
        check(vkCreateSemaphore(device.handle, &info, nullptr, &semaphore), "vkCreateSemaphore");
        VkImportSemaphoreWin32HandleInfoKHR import{.sType = VK_STRUCTURE_TYPE_IMPORT_SEMAPHORE_WIN32_HANDLE_INFO_KHR};
        import.semaphore = semaphore;
        import.handleType = VK_EXTERNAL_SEMAPHORE_HANDLE_TYPE_D3D12_FENCE_BIT;
        import.handle = handle;
        VkResult result = state.importSemaphoreWin32Handle(device.handle, &import);
        CloseHandle(handle);
        if (result != VK_SUCCESS) {
            vkDestroySemaphore(device.handle, semaphore, nullptr);
            check(result, "vkImportSemaphoreWin32HandleKHR");
        }
        return semaphore;
    }

    static u32 refreshRate(HWND window) {
        MONITORINFOEXW info{};
        info.cbSize = sizeof(info);
        DEVMODEW mode{};
        mode.dmSize = sizeof(mode);
        if (!GetMonitorInfoW(MonitorFromWindow(window, MONITOR_DEFAULTTONEAREST), &info) ||
            !EnumDisplaySettingsW(info.szDevice, ENUM_CURRENT_SETTINGS, &mode) || mode.dmDisplayFrequency < 24) return 60;
        return mode.dmDisplayFrequency;
    }

    // drops every frame that a newer one has overtaken: right away if it was not due yet, otherwise once the GPU has
    // drawn the newer one
    // must be called under the lock
    static void dropOlder(DxgiPresenter::State &s) {
        if (s.direct || !s.cpuWait) return;
        const u64 rendered = s.renderedFence->GetCompletedValue();
        for (std::size_t i = 0; i + 1 < s.jobs.size();) {
            const DxgiPresenter::State::Job &job = s.jobs[i], &newer = s.jobs[i + 1];
            if (job.vsync || newer.vsync || (!job.due && newer.rendered > rendered)) {
                i++;
                continue;
            }
            s.dropped[job.index].store(job.copied, std::memory_order_release);
            s.jobs.erase(s.jobs.begin() + static_cast<std::ptrdiff_t>(i));
        }
    }

    // waits until fewer than MAX_COPIES copies are left to be made, on the present thread and without vsync
    static void waitForCopies(DxgiPresenter::State &s) {
        const u64 before = s.queued[(s.queuedNext + s.queued.size() - MAX_COPIES) % s.queued.size()];
        while (s.copiedFence->GetCompletedValue() < before) {
            // an earlier wait may have ended just before its event was set
            ResetEvent(s.copiedEvent);
            if (FAILED(s.copiedFence->SetEventOnCompletion(before, s.copiedEvent))) return;
            WaitForSingleObject(s.copiedEvent, 20);
            std::lock_guard lock(s.mutex);
            if (s.stop || s.draining) return;
        }
    }

    // waits for Vulkan to finish the frame, on the present thread
    static void waitForFrame(DxgiPresenter::State &s, const DxgiPresenter::State::Job &job) {
        delays::Scope fence(delays::Rendered);
        // wait here, on the present thread, so that the D3D12 queue never holds a GPU-side wait on the other API's
        // fence
        // without hardware GPU scheduling Windows resolves such a wait, which leaves the GPU idle between frames
        // ASTATINE_DXGI_CPUWAIT=0 goes back to the GPU-side wait
        if (s.renderedFence->GetCompletedValue() >= job.rendered) return;
        if (SUCCEEDED(s.renderedFence->SetEventOnCompletion(job.rendered, s.renderedEvent)) &&
            WaitForSingleObject(s.renderedEvent, 5000) == WAIT_OBJECT_0) return;
        // a late event must never be mistaken for the next frame's completion
        s.cpuWait = false;
        log::warn("Vulkan completion event failed, switching to D3D12 fence waits");
    }

    static ID3D12CommandList *copyList(DxgiPresenter::State &s, u32 from, u32 to) {
        DxgiPresenter::State::Copy &copy = s.buffers[from].copies[to];
        if (copy.list) return copy.list.Get();
        hr(s.d3d->CreateCommandAllocator(D3D12_COMMAND_LIST_TYPE_DIRECT, IID_PPV_ARGS(&copy.allocator)),
           "CreateCommandAllocator");
        ComPtr<ID3D12GraphicsCommandList> list;
        hr(s.d3d->CreateCommandList(0, D3D12_COMMAND_LIST_TYPE_DIRECT, copy.allocator.Get(), nullptr, IID_PPV_ARGS(&list)),
           "CreateCommandList");
        ID3D12Resource *source = s.buffers[from].shared.Get(), *target = s.buffers[to].back.Get();
        D3D12_RESOURCE_BARRIER barriers[2]{};
        barriers[0].Type = D3D12_RESOURCE_BARRIER_TYPE_TRANSITION;
        barriers[0].Transition.pResource = target;
        barriers[0].Transition.Subresource = D3D12_RESOURCE_BARRIER_ALL_SUBRESOURCES;
        barriers[0].Transition.StateBefore = D3D12_RESOURCE_STATE_PRESENT;
        barriers[0].Transition.StateAfter = D3D12_RESOURCE_STATE_COPY_DEST;
        barriers[1].Type = D3D12_RESOURCE_BARRIER_TYPE_TRANSITION;
        barriers[1].Transition.pResource = source;
        barriers[1].Transition.Subresource = D3D12_RESOURCE_BARRIER_ALL_SUBRESOURCES;
        barriers[1].Transition.StateBefore = D3D12_RESOURCE_STATE_COMMON;
        barriers[1].Transition.StateAfter = D3D12_RESOURCE_STATE_COPY_SOURCE;
        if (s.copyTiming.times) list->EndQuery(s.copyTiming.heap.Get(), D3D12_QUERY_TYPE_TIMESTAMP, 2 * from);
        list->ResourceBarrier(2, barriers);
        list->CopyResource(target, source);
        for (D3D12_RESOURCE_BARRIER &barrier: barriers) {
            std::swap(barrier.Transition.StateBefore, barrier.Transition.StateAfter);
        }
        list->ResourceBarrier(2, barriers);
        if (s.copyTiming.times) {
            list->EndQuery(s.copyTiming.heap.Get(), D3D12_QUERY_TYPE_TIMESTAMP, 2 * from + 1);
            list->ResolveQueryData(s.copyTiming.heap.Get(), D3D12_QUERY_TYPE_TIMESTAMP, 2 * from, 2,
                                   s.copyTiming.readback.Get(), 2 * from * sizeof(u64));
        }
        hr(list->Close(), "Close");
        copy.list = list;
        return copy.list.Get();
    }

    // the copy into the back buffer and its Present, which run on the present thread
    static bool presentNow(DxgiPresenter::State &s, const DxgiPresenter::State::Job &job) {
        DxgiPresenter::State::Buffer &buffer = s.buffers[job.index];
        const u32 backIndex = s.swapchain->GetCurrentBackBufferIndex();
        if (s.direct && backIndex != job.index) {
            // out of step, as a Present before this one failed
            // nothing is shown, and the surface is created again
            hr(s.queue->Signal(s.copiedFence.Get(), job.copied), "ID3D12CommandQueue::Signal");
            return false;
        }
        const bool timing = prof::enabled;
        const u64 start = timing ? prof::now() : 0;
        // without vsync it has been drawn already (see presentLoop)
        if (s.cpuWait) waitForFrame(s, job);
        else hr(s.queue->Wait(s.renderedFence.Get(), job.rendered), "ID3D12CommandQueue::Wait");
        // the wait for Vulkan can take most of the present thread's time, so it is measured separately from the CPU
        // cost of queuing the copy
        // neither measures the copy itself on the GPU
        if (timing && s.copyTiming.times && !s.direct) {
            // read this slot before submitting its list again
            // if its last copy is still in flight, drop the timing sample without delaying presentation
            if (buffer.measuredAt && s.copiedFence->GetCompletedValue() >= buffer.measuredAt) {
                const u64 *pair = s.copyTiming.times + 2 * job.index;
                if (pair[1] >= pair[0]) {
                    s.copyTiming.ticks += pair[1] - pair[0];
                    s.copyTiming.samples++;
                }
            }
            buffer.measuredAt = job.copied;
        }
        const u64 copyStart = timing ? prof::now() : 0;
        auto copyStamp = delays::stamp();
        if (!s.direct) {
            ID3D12CommandList *lists[] = {copyList(s, job.index, backIndex)};
            s.queue->ExecuteCommandLists(1, lists);
        }
        if (!s.direct) {
            hr(s.queue->Signal(s.copiedFence.Get(), job.copied), "ID3D12CommandQueue::Signal");
            s.queued[s.queuedNext++ % s.queued.size()] = job.copied;
        }
        delays::record(delays::Copy, copyStamp);
        const u64 presentStart = timing ? prof::now() : 0;
        UINT flags = !job.vsync && s.tearing ? DXGI_PRESENT_ALLOW_TEARING : 0;
        auto presentStamp = delays::stamp();
        if (presentStamp) delays::picture(presentStamp);
        HRESULT result = s.swapchain->Present(job.vsync ? 1 : 0, flags);
        delays::record(job.vsync ? delays::Vsync : delays::Present, presentStamp);
        if (result == DXGI_ERROR_DEVICE_REMOVED || result == DXGI_ERROR_DEVICE_RESET) hr(result, "Present");
        if (FAILED(result) && flags) {
            log::warn("Present with tearing failed with HRESULT 0x%08lX, retrying without it",
                      static_cast<unsigned long>(result));
            s.tearing = false;
            delays::Scope retry(delays::Present);
            result = s.swapchain->Present(0, 0);
        }
        if (FAILED(result)) log::warn("Present failed with HRESULT 0x%08lX", static_cast<unsigned long>(result));
        // when drawing straight into the back buffers, this Present takes the buffer shown before it off the screen
        // the next frame drawn into that buffer waits for the signal behind it
        if (s.direct) hr(s.queue->Signal(s.copiedFence.Get(), job.copied), "ID3D12CommandQueue::Signal");
        const u64 waitStart = timing ? prof::now() : 0;
        // the latency wait paces a vsynced game to the screen, and without vsync there is nothing to wait for
        if (s.waitable && (job.vsync || s.alwaysWait)) {
            delays::Scope latency(delays::Latency);
            WaitForSingleObjectEx(s.waitable, 1000, TRUE);
        }
        if (timing) {
            s.spent[0] += copyStart - start;
            s.spent[1] += presentStart - copyStart;
            s.spent[2] += waitStart - presentStart;
            s.spent[3] += prof::now() - waitStart;
            if (++s.timed == 2000) {
                auto &copy = s.copyTiming;
                double gpu = copy.samples ? 1e6 * copy.ticks / copy.frequency / copy.samples : -1.0;
                log::info("[dxgi] us/present: fence=%.1f copySubmit=%.1f present=%.1f wait=%.1f tearing=%d flags=%u copyGpu=%.1f samples=%u",
                          s.spent[0] / 2e6, s.spent[1] / 2e6, s.spent[2] / 2e6, s.spent[3] / 2e6,
                          s.tearing ? 1 : 0, static_cast<unsigned>(flags), gpu, copy.samples);
                copy.samples = 0;
                copy.ticks = 0;
                for (u64 &time: s.spent) time = 0;
                s.timed = 0;
            }
        }
        return SUCCEEDED(result);
    }

    static void presentLoop(DxgiPresenter::State &s) {
        SetThreadPriority(GetCurrentThread(), THREAD_PRIORITY_ABOVE_NORMAL);
        std::unique_lock lock(s.mutex);
        for (;;) {
            s.wake.wait(lock, [&s] { return !s.jobs.empty() || s.stop; });
            if (s.jobs.empty()) return;
            if (const u64 due = s.jobs.front().due; due && s.jobs.size() == 1 && !s.stop && !s.draining && prof::now() < due) {
                s.wake.wait_for(lock, std::chrono::milliseconds(1));
                continue;
            }
            s.jobs.front().due = 0;
            if (!s.jobs.front().vsync && !s.direct && s.cpuWait) {
                const DxgiPresenter::State::Job first = s.jobs.front();
                s.busy = true;
                lock.unlock();
                waitForFrame(s, first);
                waitForCopies(s);
                lock.lock();
                // the newest frame there is now, not the one there was before waiting
                dropOlder(s);
            }
            DxgiPresenter::State::Job job = s.jobs.front();
            s.jobs.pop_front();
            s.busy = true;
            s.done.notify_all();
            lock.unlock();
            bool presented = false;
            std::string error;
            try {
                presented = presentNow(s, job);
            } catch (const std::exception &thrown) {
                error = thrown.what();
            }
            if (!presented) s.failed.store(true, std::memory_order_relaxed);
            lock.lock();
            if (!error.empty() && s.error.empty()) s.error = error;
            s.busy = false;
            s.done.notify_all();
        }
    }

    // returns once the present thread has nothing left to do, raising its error if it had one
    static void drain(DxgiPresenter::State &s) {
        if (!s.thread.joinable()) return;
        std::string error;
        {
            std::unique_lock lock(s.mutex);
            s.draining = true;
            s.wake.notify_one();
            // waitForCopies gives up
            SetEvent(s.copiedEvent);
            s.done.wait(lock, [&s] { return s.jobs.empty() && !s.busy; });
            s.draining = false;
            error.swap(s.error);
        }
        if (!error.empty()) fail(error);
    }

    DxgiPresenter::DxgiPresenter(const Device &device, void *window, u32 initialWidth, u32 initialHeight)
        : device(device), state(std::make_unique<State>()) {
        format = VK_FORMAT_B8G8R8A8_UNORM;
        layout = VK_IMAGE_LAYOUT_GENERAL;
        blitTarget = true;
        // the back buffers are created with TRANSFER_SRC, so that the renderer may draw the world straight into them
        // and copy back when something reads it
        readSource = true;
        State &s = *state;
        if (const char *buffers = std::getenv("ASTATINE_DXGI_BUFFERS")) {
            int wanted = std::atoi(buffers);
            if (wanted >= 2 && wanted <= 8) BUFFER_COUNT = static_cast<u32>(wanted);
        }
        if (const char *copies = std::getenv("ASTATINE_DXGI_COPIES")) MAX_COPIES = std::clamp(std::atoi(copies), 1, 5);
        s.window = static_cast<HWND>(window);
        s.getMemoryWin32HandleProperties = reinterpret_cast<PFN_vkGetMemoryWin32HandlePropertiesKHR>(
            vkGetDeviceProcAddr(device.handle, "vkGetMemoryWin32HandlePropertiesKHR"));
        s.importSemaphoreWin32Handle = reinterpret_cast<PFN_vkImportSemaphoreWin32HandleKHR>(
            vkGetDeviceProcAddr(device.handle, "vkImportSemaphoreWin32HandleKHR"));
        if (!s.getMemoryWin32HandleProperties || !s.importSemaphoreWin32Handle) fail("Win32 interop entry points are missing");

        hr(CreateDXGIFactory2(0, IID_PPV_ARGS(&s.factory)), "CreateDXGIFactory2");
        LUID luid;
        std::memcpy(&luid, device.luid, sizeof(luid));
        ComPtr<IDXGIAdapter1> adapter;
        hr(s.factory->EnumAdapterByLuid(luid, IID_PPV_ARGS(&adapter)), "EnumAdapterByLuid");
        hr(D3D12CreateDevice(adapter.Get(), D3D_FEATURE_LEVEL_11_0, IID_PPV_ARGS(&s.d3d)), "D3D12CreateDevice");

        D3D12_COMMAND_QUEUE_DESC queueDesc{};
        queueDesc.Type = D3D12_COMMAND_LIST_TYPE_DIRECT;
        queueDesc.Priority = D3D12_COMMAND_QUEUE_PRIORITY_HIGH;
        hr(s.d3d->CreateCommandQueue(&queueDesc, IID_PPV_ARGS(&s.queue)), "CreateCommandQueue");
        if (prof::enabled && !s.copyTiming.initialize(s.d3d.Get(), s.queue.Get()))
            log::warn("D3D12 copy timestamps unavailable");

        ComPtr<IDXGIFactory5> factory5;
        if (SUCCEEDED(s.factory.As(&factory5))) {
            BOOL allow = FALSE;
            if (SUCCEEDED(factory5->CheckFeatureSupport(DXGI_FEATURE_PRESENT_ALLOW_TEARING, &allow, sizeof(allow))))
                s.tearing = allow == TRUE;
        }
        s.tearingAllowed = s.tearing;
        s.flags = DXGI_SWAP_CHAIN_FLAG_FRAME_LATENCY_WAITABLE_OBJECT | (s.tearing ? DXGI_SWAP_CHAIN_FLAG_ALLOW_TEARING : 0);

        hr(s.d3d->CreateFence(0, D3D12_FENCE_FLAG_SHARED, IID_PPV_ARGS(&s.renderedFence)), "CreateFence");
        hr(s.d3d->CreateFence(0, D3D12_FENCE_FLAG_SHARED, IID_PPV_ARGS(&s.copiedFence)), "CreateFence");
        s.idleEvent = CreateEventW(nullptr, FALSE, FALSE, nullptr);
        if (!s.idleEvent) fail("CreateEvent failed");
        s.renderedEvent = CreateEventW(nullptr, FALSE, FALSE, nullptr);
        s.freeEvent = CreateEventW(nullptr, FALSE, FALSE, nullptr);
        s.copiedEvent = CreateEventW(nullptr, FALSE, FALSE, nullptr);
        if (!s.renderedEvent || !s.freeEvent || !s.copiedEvent) fail("CreateEvent failed");
        if (const char *cpuWait = std::getenv("ASTATINE_DXGI_CPUWAIT")) s.cpuWait = std::strcmp(cpuWait, "0") != 0;
        s.rendered = importFence(device, s, s.renderedFence.Get());
        s.copied = importFence(device, s, s.copiedFence.Get());

        DXGI_SWAP_CHAIN_DESC1 desc{};
        desc.Width = std::max(initialWidth, 1u);
        desc.Height = std::max(initialHeight, 1u);
        desc.Format = DXGI_FORMAT_B8G8R8A8_UNORM;
        desc.SampleDesc.Count = 1;
        desc.BufferUsage = DXGI_USAGE_RENDER_TARGET_OUTPUT;
        desc.BufferCount = BUFFER_COUNT;
        desc.Scaling = DXGI_SCALING_STRETCH;
        desc.SwapEffect = DXGI_SWAP_EFFECT_FLIP_DISCARD;
        desc.AlphaMode = DXGI_ALPHA_MODE_IGNORE;
        desc.Flags = s.flags;
        ComPtr<IDXGISwapChain1> swapchain1;
        hr(s.factory->CreateSwapChainForHwnd(s.queue.Get(), s.window, &desc, nullptr, nullptr, &swapchain1),
           "CreateSwapChainForHwnd");
        hr(swapchain1.As(&s.swapchain), "IDXGISwapChain3");
        s.factory->MakeWindowAssociation(s.window, DXGI_MWA_NO_ALT_ENTER | DXGI_MWA_NO_WINDOW_CHANGES);
        hr(s.swapchain->SetMaximumFrameLatency(MAX_LATENCY), "SetMaximumFrameLatency");
        s.waitable = s.swapchain->GetFrameLatencyWaitableObject();

        s.clock = std::make_unique<RefreshClock>(s.window);
        create(desc.Width, desc.Height, true);

        const char *threadChoice = std::getenv("ASTATINE_DXGI_THREAD");
        const char *waitChoice = std::getenv("ASTATINE_DXGI_WAIT");
        s.threaded = !(threadChoice && std::strcmp(threadChoice, "0") == 0);
        s.alwaysWait = waitChoice && std::strcmp(waitChoice, "1") == 0;
        // drawing straight into the back buffers is off unless ASTATINE_DXGI_DIRECT=1
        // Vulkan writes them outside the D3D12 queue, so nothing makes it wait while the compositor still holds a
        // buffer
        // under composition (screen capture, overlays) the game would then overwrite frames being shown, which flashes
        // the copy runs on the D3D12 queue, which DXGI keeps in step with the compositor
        const char *directChoice = std::getenv("ASTATINE_DXGI_DIRECT");
        s.wantDirect = directChoice && std::strcmp(directChoice, "1") == 0;
        {
            HANDLE probe = nullptr;
            HRESULT shared = s.d3d->CreateSharedHandle(s.buffers[0].back.Get(), nullptr, GENERIC_ALL, nullptr, &probe);
            log::info("[dxgi] sharing a back buffer: HRESULT 0x%08lX", static_cast<unsigned long>(shared));
            if (probe) CloseHandle(probe);
        }
        if (s.threaded) s.thread = std::thread(presentLoop, std::ref(s));
        log::info("DXGI presenter: %s, frame latency wait %s", s.threaded ? "own thread" : "render thread",
                  s.alwaysWait ? "every frame" : "with vsync only");
    }

    DxgiPresenter::~DxgiPresenter() {
        State &s = *state;
        if (s.thread.joinable()) {
            try {
                drain(s);
            } catch (const std::exception &) {
            }
            {
                std::lock_guard lock(s.mutex);
                s.stop = true;
            }
            s.wake.notify_all();
            s.thread.join();
        }
        if (s.queue) waitIdle();
        destroyBuffers();
        if (s.rendered) vkDestroySemaphore(device.handle, s.rendered, nullptr);
        if (s.copied) vkDestroySemaphore(device.handle, s.copied, nullptr);
        if (s.idleEvent) CloseHandle(s.idleEvent);
        if (s.renderedEvent) CloseHandle(s.renderedEvent);
        if (s.freeEvent) CloseHandle(s.freeEvent);
        if (s.copiedEvent) CloseHandle(s.copiedEvent);
        if (s.waitable) CloseHandle(s.waitable);
    }

    void DxgiPresenter::waitIdle() {
        State &s = *state;
        drain(s);
        u64 value = ++s.copiedValue;
        if (FAILED(s.queue->Signal(s.copiedFence.Get(), value))) return;
        if (s.copiedFence->GetCompletedValue() < value) {
            s.copiedFence->SetEventOnCompletion(value, s.idleEvent);
            WaitForSingleObject(s.idleEvent, 5000);
        }
    }

    void DxgiPresenter::destroyBuffers() {
        State &s = *state;
        retainsFrame = false;
        for (VkImageView view: views) vkDestroyImageView(device.handle, view, nullptr);
        for (VkImage image: images) vkDestroyImage(device.handle, image, nullptr);
        for (State::Buffer &buffer: s.buffers) {
            if (buffer.memory) vkFreeMemory(device.handle, buffer.memory, nullptr);
        }
        views.clear();
        images.clear();
        s.buffers.clear();
    }

    static constexpr VkImageUsageFlags sharedUsage = VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT |
        VK_IMAGE_USAGE_TRANSFER_SRC_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT;

    static bool canSampleSharedImage(const Device &device, VkFormat format, u32 width, u32 height) {
        VkPhysicalDeviceExternalImageFormatInfo external{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_EXTERNAL_IMAGE_FORMAT_INFO};
        external.handleType = VK_EXTERNAL_MEMORY_HANDLE_TYPE_D3D12_RESOURCE_BIT;
        VkPhysicalDeviceImageFormatInfo2 info{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_IMAGE_FORMAT_INFO_2, &external};
        info.format = format;
        info.type = VK_IMAGE_TYPE_2D;
        info.tiling = VK_IMAGE_TILING_OPTIMAL;
        info.usage = sharedUsage | VK_IMAGE_USAGE_SAMPLED_BIT;
        VkExternalImageFormatProperties support{VK_STRUCTURE_TYPE_EXTERNAL_IMAGE_FORMAT_PROPERTIES};
        VkImageFormatProperties2 properties{VK_STRUCTURE_TYPE_IMAGE_FORMAT_PROPERTIES_2, &support};
        if (!vkGetPhysicalDeviceImageFormatProperties2KHR ||
            vkGetPhysicalDeviceImageFormatProperties2KHR(device.physical, &info, &properties) != VK_SUCCESS) return false;
        const auto &limits = properties.imageFormatProperties;
        return (support.externalMemoryProperties.externalMemoryFeatures & VK_EXTERNAL_MEMORY_FEATURE_IMPORTABLE_BIT) &&
               (limits.sampleCounts & VK_SAMPLE_COUNT_1_BIT) && width <= limits.maxExtent.width && height <= limits.maxExtent.height;
    }

    bool DxgiPresenter::create(u32 requestedWidth, u32 requestedHeight, bool vsync) {
        State &s = *state;
        s.vsync = vsync;
        s.refresh = 1'000'000'000 / refreshRate(s.window);
        // one failed Present must not turn it off for good
        s.tearing = s.tearingAllowed;
        if (requestedWidth == 0 || requestedHeight == 0) return false;
        waitIdle();
        destroyBuffers();
        hr(s.swapchain->ResizeBuffers(BUFFER_COUNT, requestedWidth, requestedHeight, DXGI_FORMAT_B8G8R8A8_UNORM, s.flags),
           "ResizeBuffers");
        width = requestedWidth;
        height = requestedHeight;
        s.nextIndex = s.swapchain->GetCurrentBackBufferIndex();
        s.direct = s.wantDirect && !vsync && s.tearing;
        // never request shader access to DXGI back buffers
        // only the private D3D12 intermediates have a matching resource description and stay ours until sync()
        sampleable = !s.direct && !s.samplingFailed && canSampleSharedImage(device, format, width, height);
        // a driver can advertise a sampleable format yet reject this particular external allocation
        // retry the original usage once, including on resize
        auto retryWithoutSampling = [&]() {
            s.samplingFailed = true;
            log::warn("Cannot sample the shared image, keeping the scene copy");
            return create(requestedWidth, requestedHeight, vsync);
        };
        s.failed.store(false, std::memory_order_relaxed);
        s.buffers.resize(BUFFER_COUNT);
        images.resize(BUFFER_COUNT, VK_NULL_HANDLE);
        views.resize(BUFFER_COUNT, VK_NULL_HANDLE);

        for (u32 i = 0; i < BUFFER_COUNT; i++) {
            State::Buffer &buffer = s.buffers[i];
            hr(s.swapchain->GetBuffer(i, IID_PPV_ARGS(&buffer.back)), "GetBuffer");

            if (!s.direct) {
            D3D12_HEAP_PROPERTIES heap{.Type = D3D12_HEAP_TYPE_DEFAULT};
            D3D12_RESOURCE_DESC desc{};
            desc.Dimension = D3D12_RESOURCE_DIMENSION_TEXTURE2D;
            desc.Width = width;
            desc.Height = height;
            desc.DepthOrArraySize = 1;
            desc.MipLevels = 1;
            desc.Format = DXGI_FORMAT_B8G8R8A8_UNORM;
            desc.SampleDesc.Count = 1;
            desc.Layout = D3D12_TEXTURE_LAYOUT_UNKNOWN;
            desc.Flags = D3D12_RESOURCE_FLAG_ALLOW_RENDER_TARGET;
            hr(s.d3d->CreateCommittedResource(&heap, D3D12_HEAP_FLAG_SHARED, &desc, D3D12_RESOURCE_STATE_COMMON, nullptr,
                                              IID_PPV_ARGS(&buffer.shared)), "CreateCommittedResource");
            }
            ID3D12Resource *target = s.direct ? buffer.back.Get() : buffer.shared.Get();

            VkExternalMemoryImageCreateInfoKHR external{.sType = VK_STRUCTURE_TYPE_EXTERNAL_MEMORY_IMAGE_CREATE_INFO_KHR};
            external.handleTypes = VK_EXTERNAL_MEMORY_HANDLE_TYPE_D3D12_RESOURCE_BIT;
            VkImageCreateInfo imageInfo{.sType = VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO, .pNext = &external};
            imageInfo.imageType = VK_IMAGE_TYPE_2D;
            imageInfo.format = format;
            imageInfo.extent = {width, height, 1};
            imageInfo.mipLevels = 1;
            imageInfo.arrayLayers = 1;
            imageInfo.samples = VK_SAMPLE_COUNT_1_BIT;
            imageInfo.tiling = VK_IMAGE_TILING_OPTIMAL;
            imageInfo.usage = sharedUsage;
            if (sampleable) imageInfo.usage |= VK_IMAGE_USAGE_SAMPLED_BIT;
            imageInfo.sharingMode = VK_SHARING_MODE_EXCLUSIVE;
            imageInfo.initialLayout = VK_IMAGE_LAYOUT_UNDEFINED;
            VkImage image;
            VkResult result = vkCreateImage(device.handle, &imageInfo, nullptr, &image);
            if (result != VK_SUCCESS && sampleable) return retryWithoutSampling();
            check(result, "vkCreateImage");
            images[i] = image;

            HANDLE handle = nullptr;
            HRESULT sharedResult = s.d3d->CreateSharedHandle(target, nullptr, GENERIC_ALL, nullptr, &handle);
            if (FAILED(sharedResult) && s.direct) {
                log::warn("The back buffers cannot be shared (HRESULT 0x%08lX), copying each frame instead",
                          static_cast<unsigned long>(sharedResult));
                s.wantDirect = false;
                return create(requestedWidth, requestedHeight, vsync);
            }
            hr(sharedResult, "CreateSharedHandle");
            VkMemoryRequirements requirements;
            vkGetImageMemoryRequirements(device.handle, images[i], &requirements);
            u32 typeBits = requirements.memoryTypeBits;
            VkMemoryWin32HandlePropertiesKHR properties{.sType = VK_STRUCTURE_TYPE_MEMORY_WIN32_HANDLE_PROPERTIES_KHR};
            if (s.getMemoryWin32HandleProperties(device.handle, VK_EXTERNAL_MEMORY_HANDLE_TYPE_D3D12_RESOURCE_BIT, handle,
                                                 &properties) == VK_SUCCESS && (typeBits & properties.memoryTypeBits)) {
                typeBits &= properties.memoryTypeBits;
            }
            VkMemoryDedicatedAllocateInfoKHR dedicated{.sType = VK_STRUCTURE_TYPE_MEMORY_DEDICATED_ALLOCATE_INFO_KHR};
            dedicated.image = images[i];
            VkImportMemoryWin32HandleInfoKHR import{.sType = VK_STRUCTURE_TYPE_IMPORT_MEMORY_WIN32_HANDLE_INFO_KHR};
            import.pNext = &dedicated;
            import.handleType = VK_EXTERNAL_MEMORY_HANDLE_TYPE_D3D12_RESOURCE_BIT;
            import.handle = handle;
            VkMemoryAllocateInfo allocate{.sType = VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO, .pNext = &import};
            allocate.allocationSize = requirements.size;
            try {
                allocate.memoryTypeIndex = device.memoryType(typeBits, VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT);
            } catch (const std::exception &) {
                CloseHandle(handle);
                if (sampleable) return retryWithoutSampling();
                throw;
            }
            VkDeviceMemory memory;
            result = vkAllocateMemory(device.handle, &allocate, nullptr, &memory);
            CloseHandle(handle);
            if (result != VK_SUCCESS && sampleable) return retryWithoutSampling();
            if (result != VK_SUCCESS && s.direct) {
                log::warn("Vulkan cannot draw into the back buffers (VkResult %d), copying each frame instead",
                          static_cast<int>(result));
                s.wantDirect = false;
                return create(requestedWidth, requestedHeight, vsync);
            }
            check(result, "vkAllocateMemory");
            buffer.memory = memory;
            result = vkBindImageMemory(device.handle, images[i], buffer.memory, 0);
            if (result != VK_SUCCESS && sampleable) return retryWithoutSampling();
            check(result, "vkBindImageMemory");

            VkImageViewCreateInfo viewInfo{.sType = VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO};
            viewInfo.image = images[i];
            viewInfo.viewType = VK_IMAGE_VIEW_TYPE_2D;
            viewInfo.format = format;
            viewInfo.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
            VkImageView view;
            result = vkCreateImageView(device.handle, &viewInfo, nullptr, &view);
            if (result != VK_SUCCESS && sampleable) return retryWithoutSampling();
            check(result, "vkCreateImageView");
            views[i] = view;

            buffer.copies.resize(BUFFER_COUNT);
        }
        retainsFrame = !s.direct;
        log::info("[dxgi] %ux%u, %u buffers, %s", width, height, BUFFER_COUNT, s.direct ? "drawing into the back buffers" : "copying each frame");
        return true;
    }

    int DxgiPresenter::acquire(VkSemaphore) {
        State &s = *state;
        if (s.direct) return static_cast<int>(s.threaded ? s.nextIndex : s.swapchain->GetCurrentBackBufferIndex());
        // the next image whose copy has been made or dropped
        // the one shown last can still be read back (reclaim)
        for (u32 tries = 0;; tries++) {
            const u64 done = s.copiedFence->GetCompletedValue();
            u32 oldest = s.nextIndex;
            for (u32 i = 0; i + 1 < BUFFER_COUNT; i++) {
                const u32 index = (s.nextIndex + i) % BUFFER_COUNT;
                const u64 copiedAt = s.buffers[index].copiedAt;
                if (done >= copiedAt || s.isDropped(index)) return static_cast<int>(index);
                if (copiedAt < s.buffers[oldest].copiedAt) oldest = index;
            }
            // nothing reads the last one back any more, as the next frame begins
            const u32 last = (s.nextIndex + BUFFER_COUNT - 1) % BUFFER_COUNT;
            if (s.isDropped(last)) return static_cast<int>(last);
            // drawing into the oldest would make the GPU wait for its copy, and with it everything after
            // frames that wait to be shown make room instead, also while the present thread is stuck inside Present
            if (!s.threaded || s.vsync.load(std::memory_order_relaxed) || tries == 50 ||
                FAILED(s.copiedFence->SetEventOnCompletion(s.buffers[oldest].copiedAt, s.freeEvent)))
                return static_cast<int>(oldest);
            {
                std::lock_guard lock(s.mutex);
                const std::size_t before = s.jobs.size();
                dropOlder(s);
                if (s.jobs.size() != before) continue;
            }
            WaitForSingleObject(s.freeEvent, 1);
        }
    }

    // when the next picture is due, so that the middle of the screen, where the player aims, shows one that is equally
    // old in every refresh
    // at a pace of their own, the pictures drift against the refreshes, and a turning camera then jumps ahead and falls
    // back although the game drew it evenly
    static u64 nextInStep(const DxgiPresenter::State &s, const RefreshClock::Beat &beat, u64 now) {
        const double count = std::max(2.0, std::ceil(beat.period / 2'100'000)), step = beat.period / count;
        // a game that has few frames to choose from would only show them late
        // while Windows holds the images, its own pace decides
        if (s.frameTime > step / 2 || now < s.heldUntil) return 0;
        // the slowest copies take 1.3 ms longer than most, and have to be on the screen in time as well
        // with only two or three pictures in a refresh, that would change them right above and below the middle
        const double early = count > 3 ? 1'300'000 : step * 0.4;
        const double first = beat.start + beat.period / 2 - early - s.untilCopied;
        const double earliest = static_cast<double>(now) + step / 2;
        return static_cast<u64>(first + std::ceil((earliest - first) / step) * step);
    }

    // on the render thread, before a frame is given to the GPU, the last frame to be shown gets its turn first
    // only one frame may already be in line behind it, which keeps the GPU busy meanwhile
    // without hardware GPU scheduling, Windows leaves a GPU that always has the next frame waiting to the game alone
    // the copies onto the screen would then starve, which is a frozen picture at a higher FPS than ever
    // a copy that is still not made when the GPU has had nothing to draw for a moment is held by Windows, and no reason
    // to wait
    static void takeTurns(DxgiPresenter::State &s) {
        constexpr u64 SPIN = 500'000; // nanoseconds
        const DxgiPresenter::State::Shown frame = s.shown.copied == s.copiedValue ? s.shownBefore : s.shown;
        const u64 start = prof::now(), patience = start < s.heldUntil ? 250'000 : 1'000'000;
        u64 idleSince = 0;
        while (s.copiedFence->GetCompletedValue() < frame.copied &&
               s.dropped[frame.index].load(std::memory_order_acquire) != frame.copied) {
            const u64 now = prof::now();
            if (s.renderedFence->GetCompletedValue() < s.renderedValue) idleSince = 0;
            else if (!idleSince) idleSince = now;
            else if (now - idleSince >= patience) {
                // for a second no picture is waited for that long, then Windows has to show again that it holds them
                if (start >= s.heldUntil) s.heldUntil = now + 1'000'000'000;
                delays::held();
                return;
            }
            if (idleSince || now - start < SPIN) {
                std::this_thread::yield();
                continue;
            }
            // with a slow GPU, sleep while it draws
            ResetEvent(s.freeEvent);
            if (SUCCEEDED(s.copiedFence->SetEventOnCompletion(frame.copied, s.freeEvent))) WaitForSingleObject(s.freeEvent, 1);
        }
    }

    void DxgiPresenter::sync(SubmitSync &sync, VkCommandBuffer commands, u32 index, bool first, bool presenting) {
        State &s = *state;
        takeTurns(s);
        sync.timeline = true;
        u64 copiedAt = s.buffers[index].copiedAt;
        if (first && s.copiedFence->GetCompletedValue() < copiedAt && !s.isDropped(index)) {
            sync.wait(s.copied, VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT | VK_PIPELINE_STAGE_TRANSFER_BIT |
                      VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT,
                      copiedAt);
        } else if (first && s.isDropped(index) && s.renderedFence->GetCompletedValue() < s.buffers[index].renderedAt) {
            // dropped while the GPU was still drawing it
            sync.wait(s.rendered, VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT | VK_PIPELINE_STAGE_TRANSFER_BIT |
                      VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT,
                      s.buffers[index].renderedAt);
        }
        if (presenting) {
            VkImageMemoryBarrier barrier{.sType = VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER};
            barrier.srcAccessMask = VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT | VK_ACCESS_TRANSFER_READ_BIT |
                                    VK_ACCESS_TRANSFER_WRITE_BIT;
            if (sampleable) barrier.srcAccessMask |= VK_ACCESS_SHADER_READ_BIT;
            barrier.oldLayout = VK_IMAGE_LAYOUT_GENERAL;
            barrier.newLayout = VK_IMAGE_LAYOUT_GENERAL;
            barrier.srcQueueFamilyIndex = device.queueFamily;
            barrier.dstQueueFamilyIndex = VK_QUEUE_FAMILY_EXTERNAL_KHR;
            barrier.image = images[index];
            barrier.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
            vkCmdPipelineBarrier(commands, VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT | VK_PIPELINE_STAGE_TRANSFER_BIT |
                                 VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT,
                                 VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, 0, 0, nullptr, 0, nullptr, 1, &barrier);
            sync.signal(s.rendered, ++s.renderedValue);
        }
    }

    void DxgiPresenter::reclaim(SubmitSync &sync, VkCommandBuffer commands, u32 index) {
        State &s = *state;
        if (!retainsFrame || index >= s.buffers.size()) fail("Cannot reclaim this DXGI image");
        const u64 copiedAt = s.buffers[index].copiedAt;
        if (!copiedAt || copiedAt != s.copiedValue || copiedAt == s.reclaimedValue)
            fail("DXGI frame is stale or already reclaimed");

        // ensure the present thread has queued the signal or reported its error
        // the timeline wait then covers the actual D3D12 read of the private image
        drain(s);
        if (s.copiedFence->GetCompletedValue() == ~0ull) fail("DXGI device lost during frame readback");
        sync.timeline = true;
        if (s.isDropped(index)) sync.wait(s.rendered, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, s.renderedValue);
        else sync.wait(s.copied, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, copiedAt);
        VkImageMemoryBarrier barrier{.sType = VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER};
        barrier.dstAccessMask = VK_ACCESS_TRANSFER_READ_BIT;
        barrier.oldLayout = VK_IMAGE_LAYOUT_GENERAL;
        barrier.newLayout = VK_IMAGE_LAYOUT_GENERAL;
        barrier.srcQueueFamilyIndex = VK_QUEUE_FAMILY_EXTERNAL_KHR;
        barrier.dstQueueFamilyIndex = device.queueFamily;
        barrier.image = images[index];
        barrier.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
        vkCmdPipelineBarrier(commands, VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT,
                             0, 0, nullptr, 0, nullptr, 1, &barrier);
        // Vulkan owns the slot until sync() releases it with a newly rendered frame
        if (prof::enabled && !s.reclaimedValue) log::info("[dxgi] Reading the previous frame from a private image");
        s.reclaimedValue = copiedAt;
    }

    bool DxgiPresenter::present(u32 index) {
        State &s = *state;
        State::Job job;
        job.index = index;
        job.rendered = s.renderedValue;
        job.copied = ++s.copiedValue;
        job.vsync = s.vsync.load(std::memory_order_relaxed);
        delays::frame(s.refresh);
        // when copying, the buffer is free again once its own copy ran
        // when drawing directly, this Present frees the buffer shown before it
        s.buffers[s.direct ? (index + BUFFER_COUNT - 1) % BUFFER_COUNT : index].copiedAt = job.copied;
        if (!s.threaded) return presentNow(s, job);
        s.buffers[index].renderedAt = job.rendered;
        if (!job.vsync && !s.direct && s.cpuWait) {
            const u64 now = prof::now();
            s.frameTime += (std::min(static_cast<double>(now - s.lastFrame), 20'000'000.0) - s.frameTime) / 64;
            s.lastFrame = now;
            if (s.shown.made && s.copiedFence->GetCompletedValue() >= s.shown.copied) {
                s.untilCopied += (std::min(static_cast<double>(now - s.shown.made), 20'000'000.0) - s.untilCopied) / 64;
                s.shown.made = 0;
            }
            if (now >= s.nextShow) {
                // a recorder copies the pictures that are presented, which here is every frame, already evenly spaced
                u64 every = pacer::active.load(std::memory_order_relaxed) ? 0 : std::min<u64>(s.refresh / 2, 2'083'333);
                // while Windows holds the images, four in a refresh are the most it takes without making copies wait
                if (now < s.heldUntil) every = std::max(every, s.refresh / 4);
                s.nextShow = std::max(s.nextShow + every, now);
                if (const auto beat = s.clock->beat(); every && beat.period) {
                    if (const u64 next = nextInStep(s, beat, now)) s.nextShow = next;
                }
                s.shownBefore = s.shown;
                s.shown = {index, job.copied, now};
            } else {
                job.due = s.nextShow;
            }
        }
        std::string error;
        {
            std::unique_lock lock(s.mutex);
            if (job.vsync || s.direct || !s.cpuWait) s.done.wait(lock, [&s] { return s.jobs.empty(); });
            error.swap(s.error);
            s.jobs.push_back(job);
            dropOlder(s);
        }
        s.wake.notify_one();
        if (!error.empty()) fail(error);
        s.nextIndex = (index + 1) % BUFFER_COUNT;
        // a frame that could not be shown is reported one frame late, and the surface is then created again
        return !s.failed.exchange(false, std::memory_order_relaxed);
    }

    bool DxgiPresenter::setVsync(bool enabled) {
        State &s = *state;
        s.vsync = enabled;
        // drawing into the back buffers is only done without vsync, so that choice needs the surface created again
        return (s.wantDirect && !enabled && s.tearing) != s.direct;
    }
} // namespace at

#endif
