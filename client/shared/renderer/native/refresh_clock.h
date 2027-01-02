#pragma once

#include <windows.h>
#include <dxgi1_6.h>
#include <wrl/client.h>

#include <atomic>
#include <chrono>
#include <cmath>
#include <cstdint>
#include <mutex>
#include <thread>

// knows when the screen a window is on starts each of its refreshes.
//
// Windows only tells by waiting for one, so a thread does that now and then and works out the ones in between
namespace at {
    class RefreshClock {
    public:
        struct Beat {
            // the start of some refresh, in nanoseconds of the steady clock, and the time between two
            double start = 0, period = 0;
        };

        explicit RefreshClock(HWND window) : window(window), thread([this] { run(); }) {}

        ~RefreshClock() {
            stop.store(true, std::memory_order_relaxed);
            thread.join();
        }

        RefreshClock(const RefreshClock &) = delete;
        RefreshClock &operator=(const RefreshClock &) = delete;

        // called on any thread. the period is 0 while it is not known
        Beat beat() const {
            std::lock_guard lock(mutex);
            return known;
        }

    private:
        static double now() {
            return static_cast<double>(std::chrono::duration_cast<std::chrono::nanoseconds>(
                std::chrono::steady_clock::now().time_since_epoch()).count());
        }

        void publish(Beat beat) {
            std::lock_guard lock(mutex);
            known = beat;
        }

        bool find(HMONITOR monitor) {
            output.Reset();
            Microsoft::WRL::ComPtr<IDXGIFactory1> factory;
            if (FAILED(CreateDXGIFactory1(IID_PPV_ARGS(&factory)))) return false;
            Microsoft::WRL::ComPtr<IDXGIAdapter1> adapter;
            for (UINT a = 0; factory->EnumAdapters1(a, adapter.ReleaseAndGetAddressOf()) == S_OK; a++) {
                Microsoft::WRL::ComPtr<IDXGIOutput> candidate;
                for (UINT o = 0; adapter->EnumOutputs(o, candidate.ReleaseAndGetAddressOf()) == S_OK; o++) {
                    DXGI_OUTPUT_DESC desc{};
                    if (FAILED(candidate->GetDesc(&desc)) || desc.Monitor != monitor) continue;
                    output = candidate;
                    return true;
                }
            }
            return false;
        }

        // measures a run of refreshes, as the rate Windows gives is rounded
        bool start(Beat &beat) {
            constexpr int COUNT = 48;
            double first = 0, last = 0;
            for (int i = 0; i <= COUNT; i++) {
                if (stop.load(std::memory_order_relaxed) || FAILED(output->WaitForVBlank())) return false;
                last = now();
                if (!i) first = last;
            }
            beat = {last, (last - first) / COUNT};
            // a screen that is off makes the wait end at once
            return beat.period > 1e6 && beat.period < 5e7;
        }

        void run() {
            SetThreadPriority(GetCurrentThread(), THREAD_PRIORITY_HIGHEST);
            HMONITOR monitor = nullptr;
            Beat beat;
            int wrong = 0;
            while (!stop.load(std::memory_order_relaxed)) {
                const HMONITOR current = MonitorFromWindow(window, MONITOR_DEFAULTTONEAREST);
                if (current != monitor || !beat.period) {
                    publish({});
                    beat = {};
                    monitor = current;
                    wrong = 0;
                    if (!find(monitor) || !start(beat)) {
                        beat = {};
                        pause(2000);
                        continue;
                    }
                    publish(beat);
                }
                pause(20);
                if (FAILED(output->WaitForVBlank())) {
                    beat = {};
                    continue;
                }
                const double time = now(), count = std::round((time - beat.start) / beat.period);
                if (count < 1) continue;
                const double late = time - beat.start - count * beat.period;
                beat.start += count * beat.period;
                if (std::abs(late) > beat.period / 8) {
                    // one of them is a thread woken late, many are a screen with another rate
                    if (++wrong > 12) beat = {};
                    continue;
                }
                wrong = 0;
                beat.start += late * 0.1;
                beat.period += late * 0.01 / count;
                publish(beat);
            }
        }

        void pause(int milliseconds) const {
            for (int i = 0; i < milliseconds && !stop.load(std::memory_order_relaxed); i += 20) Sleep(20);
        }

        HWND window;
        Microsoft::WRL::ComPtr<IDXGIOutput> output;
        mutable std::mutex mutex;
        Beat known;
        std::atomic<bool> stop{false};
        std::thread thread;
    };
}
