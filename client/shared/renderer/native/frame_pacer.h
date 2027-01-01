#pragma once

#include "core/prof.h"

#include <algorithm>
#include <atomic>
#include <cstdint>
#include <cstdio>
#include <thread>

#ifdef _WIN32
// <windows.h> is not included, as its macros break names of the renderer
extern "C" {
    __declspec(dllimport) void *__stdcall OpenMutexW(unsigned long access, int inherit, const wchar_t *name);
    __declspec(dllimport) int __stdcall CloseHandle(void *handle);
    __declspec(dllimport) unsigned long __stdcall GetCurrentProcessId();
}
#endif

// spaces frames evenly while the screen is recorded.
//
// when the GPU is at its limit, frames reach the screen in bursts of three to five, followed by up to 1.8 ms without
// any while the GPU works for OBS and the desktop. a recorder only sees the last frame of a burst, so a 600 FPS
// recording of a game at 2,000 FPS had 513 different frames. spacing them evenly just below what the GPU can do gives
// 593
namespace at::pacer {
    // "Steady presentation" in the menu, which holds back more for Desktop Capture and very high recording rates
    inline std::atomic<bool> recording{false};
    // frames are drawn for a video file and the window only shows the progress, so never wait
    inline std::atomic<bool> offline{false};
    // whether frames are being spaced for a recorder
    inline std::atomic<bool> active{false};

    class FramePacer {
    public:
        // called before a frame is recorded. `gpuBehind` is whether the GPU still works on the last frame
        template<class Behind>
        void wait(Behind gpuBehind) {
            const bool strong = recording.load(std::memory_order_relaxed);
            std::uint64_t now = prof::now();
            const bool wanted = !offline.load(std::memory_order_relaxed) && (strong || captured(now));
            active.store(wanted, std::memory_order_relaxed);
            if (!wanted) {
                next = 0;
                return;
            }
            while (now < next) {
                std::this_thread::yield();
                now = prof::now();
            }
            // settles where the GPU is still behind on two of three frames (strong) or four of five
            interval = std::clamp(interval * (gpuBehind() ? (strong ? 1.001 : 1.0005) : 0.998), SHORTEST, LONGEST);
            next = std::max(next + static_cast<std::uint64_t>(interval), now);
        }

    private:
        // these are nanoseconds. games slower than the longest are left alone
        static constexpr double SHORTEST = 100'000, LONGEST = 1'500'000;

        bool captured(std::uint64_t now) {
#ifdef _WIN32
            if (now < nextCheck) return hooked;
            nextCheck = now + 1'000'000'000;
            wchar_t name[48];
            swprintf_s(name, L"CaptureHook_KeepAlive%lu", GetCurrentProcessId());
            // SYNCHRONIZE
            void *mutex = OpenMutexW(0x00100000, 0, name);
            hooked = mutex != nullptr;
            if (mutex) CloseHandle(mutex);
#endif
            return hooked;
        }

        double interval = SHORTEST;
        std::uint64_t next = 0, nextCheck = 0;
        bool hooked = false;
    };
}
