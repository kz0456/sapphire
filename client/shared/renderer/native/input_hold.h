#pragma once

#include <atomic>
#include <cstdint>
#include <cstdlib>
#include <cstring>

// holds the game until the GPU has finished the frame before the last one.
//
// when the GPU is at its limit, one frame waits between the game and the render thread and two more at the GPU. input
// is read before that, so it reaches the screen four frames late, and this halves it. the game and the render thread
// then have to do their work one after the other within the time of one frame, so it is only done while they have time
// left
namespace at {
    class InputHold {
    public:
        // called on the render thread with the time it worked, and the time it waited for the GPU or the screen
        void worked(std::uint64_t nanos) { add(work, nanos); }
        void waited(std::uint64_t nanos) { add(wait, nanos); }

        // called on any thread. whether the render thread waits for the frame before the last one, and the game for the
        // render thread
        bool active() const { return holding.load(std::memory_order_relaxed); }

        // called on the game thread once per frame with its own time without waiting, and the time since the last frame
        void frame(std::uint64_t game, std::uint64_t period, bool allowed) {
            const std::uint64_t worked = work.load(std::memory_order_relaxed), waited = wait.load(std::memory_order_relaxed);
            smooth(gameTime, game);
            smooth(renderTime, worked - lastWork);
            smooth(waitTime, waited - lastWait);
            smooth(frameTime, period);
            lastWork = worked;
            lastWait = waited;
            bool hold = active();
            // below 1 ms per frame, there is little to gain and waking up threads costs too much of it
            if (!allowed || !ENABLED || frameTime < SHORTEST) hold = false;
            else if (hold) hold = waitTime > frameTime * 0.08;
            else hold = gameTime + renderTime < frameTime * 0.8;
            if (hold != active()) {
                holding.store(hold, std::memory_order_relaxed);
                // the averages of one mode say little about the other, so start again halfway between the limits
                waitTime = frameTime * 0.2;
            }
        }

    private:
        static constexpr double SHORTEST = 1'000'000;
        // ASTATINE_HOLD=0 turns this off for comparisons
        static inline const bool ENABLED = [] {
            const char *value = std::getenv("ASTATINE_HOLD");
            return !value || std::strcmp(value, "0") != 0;
        }();

        static void add(std::atomic<std::uint64_t> &sum, std::uint64_t nanos) {
            // there is only one writer
            sum.store(sum.load(std::memory_order_relaxed) + nanos, std::memory_order_relaxed);
        }

        static void smooth(double &average, std::uint64_t value) {
            // a loading screen or a long frame must not count for longer than one frame of it
            const double capped = value > 100'000'000 ? 100'000'000.0 : static_cast<double>(value);
            average += (capped - average) / 32;
        }

        std::atomic<std::uint64_t> work{0}, wait{0};
        std::atomic<bool> holding{false};
        double gameTime = 0, renderTime = 0, waitTime = 0, frameTime = 0;
        std::uint64_t lastWork = 0, lastWait = 0;
    };
}
