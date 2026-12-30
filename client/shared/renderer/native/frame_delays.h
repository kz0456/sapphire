#pragma once

#include "core/prof.h"

#include <algorithm>
#include <array>
#include <atomic>
#include <mutex>

namespace at::delays {
    // ProfilerReport reads these IDs. timings of the game, render and display threads overlap and must not be added up
    enum Stage { GameWait, WorkerWake, RenderWork, Fence, Submit, Handoff, Rendered, Copy, Present, Vsync, Acquire,
                 Prepare, Latency, Drain };

    struct Event {
        Stage stage;
        std::uint64_t start;
        std::uint64_t elapsed;
    };

    struct Recording {
        static constexpr size_t CAPACITY = 128;
        std::array<Event, CAPACITY> slowest{};
        std::uint64_t count = 0;

        size_t size() const { return (std::min)(static_cast<size_t>(count), slowest.size()); }
    };

    // what reached the screen. FPS do not show this, as a game can draw 3,000 frames per second and still show the same
    // picture
    struct Pictures {
        static constexpr std::uint64_t STEP = 100'000; // nanoseconds; the last one is for everything longer
        std::array<std::uint32_t, 512> gaps{};
        std::uint64_t frames = 0, shown = 0, held = 0, late = 0, worst = 0, last = 0, refresh = 0;

        // the gap that this share of all gaps does not exceed
        std::uint64_t gap(double part) const {
            std::uint64_t left = static_cast<std::uint64_t>(part * static_cast<double>(shown ? shown - 1 : 0));
            for (size_t i = 0; i < gaps.size(); i++) {
                if (left < gaps[i]) return (std::min)((i + 1) * STEP, worst);
                left -= gaps[i];
            }
            return worst;
        }
    };

    inline Recording recording;
    inline Pictures pictures;
    inline std::mutex lock;
    inline std::atomic<std::uint64_t> origin{0};

    inline void begin() {
        std::lock_guard guard(lock);
        recording.count = 0;
        pictures = {};
        origin.store(prof::now(), std::memory_order_release);
    }

    inline Recording end() {
        std::lock_guard guard(lock);
        origin.store(0, std::memory_order_release);
        return recording;
    }

    inline std::uint64_t stamp() {
        return origin.load(std::memory_order_relaxed) ? prof::now() : 0;
    }

    inline void record(Stage stage, std::uint64_t start) {
        if (!start) return;
        auto elapsed = prof::now() - start;
        if (elapsed < 4'000'000) return;

        std::lock_guard guard(lock);
        const auto session = origin.load(std::memory_order_relaxed);
        // this includes a stop or restart
        if (!session || start < session) return;
        auto &events = recording.slowest;
        auto shorter = [](const Event &a, const Event &b) { return a.elapsed > b.elapsed; };
        if (++recording.count > events.size()) {
            if (elapsed <= events.front().elapsed) return;
            std::pop_heap(events.begin(), events.end(), shorter);
        }
        auto last = events.begin() + recording.size();
        last[-1] = {stage, start - session, elapsed};
        std::push_heap(events.begin(), last, shorter);
    }

    // called on the render thread when a frame is finished, even if it is not shown. `refresh` is the interval of the
    // screen in nanoseconds
    inline void frame(std::uint64_t refresh) {
        if (!origin.load(std::memory_order_relaxed)) return;
        std::lock_guard guard(lock);
        pictures.frames++;
        pictures.refresh = refresh;
    }

    // called on the render thread when Windows held back a picture although the GPU was idle
    inline void held() {
        if (!origin.load(std::memory_order_relaxed)) return;
        std::lock_guard guard(lock);
        pictures.held++;
    }

    // called on the present thread when a picture goes to the screen
    inline void picture(std::uint64_t now) {
        std::lock_guard guard(lock);
        if (pictures.last && now > pictures.last) {
            const std::uint64_t gap = now - pictures.last;
            pictures.gaps[(std::min)(static_cast<size_t>(gap / Pictures::STEP), pictures.gaps.size() - 1)]++;
            pictures.worst = (std::max)(pictures.worst, gap);
            // after 1.5 refreshes, the screen has shown the last picture twice
            if (pictures.refresh && gap > pictures.refresh * 3 / 2) pictures.late++;
        }
        pictures.last = now;
        pictures.shown++;
    }

    struct Scope {
        Stage stage;
        std::uint64_t start = stamp();
        explicit Scope(Stage stage) : stage(stage) {}
        ~Scope() { record(stage, start); }
    };
}
