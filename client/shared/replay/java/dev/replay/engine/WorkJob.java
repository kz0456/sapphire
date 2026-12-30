package dev.replay.engine;

import dev.replay.api.Job;
import dev.replay.api.ReplayError;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * The side of a {@link Job} which does the work.
 *
 * <p>Can be used from any thread. Anything after the end is ignored.
 */
public class WorkJob<T> implements Job<T> {
  private final Executor loop;
  private final List<Consumer<Job<T>>> callbacks = new ArrayList<>();
  private Runnable onCancel;
  private T result;
  private ReplayError error;
  private volatile State state = State.RUNNING;
  private volatile double progress = -1;
  private volatile long eta = -1;

  /**
   * Create a job.
   *
   * @param loop Runs its tasks on the client thread in the next game loop.
   */
  public WorkJob(Executor loop) {
    this.loop = loop;
  }

  public void progress(double value) {
    if (state == State.RUNNING && value > progress) progress = Math.min(1, value);
  }

  public void eta(long millis) {
    eta = millis;
  }

  public void done(T value) {
    end(State.DONE, value, null);
  }

  public void fail(ReplayError why) {
    end(State.FAILED, null, why);
  }

  /**
   * Run something once when the job is canceled, or now if it already was.
   */
  public void onCancel(Runnable stop) {
    synchronized (this) {
      if (state == State.RUNNING) {
        onCancel = stop;
        return;
      }
      if (state != State.CANCELLED) return;
    }
    stop.run();
  }

  @Override
  public void cancel() {
    Runnable stop;
    synchronized (this) {
      if (state != State.RUNNING) return;
      stop = onCancel;
      end(State.CANCELLED, null, null);
    }
    if (stop != null) stop.run();
  }

  private synchronized void end(State how, T value, ReplayError why) {
    if (state != State.RUNNING) return;
    result = value;
    error = why;
    if (how == State.DONE) progress = 1;
    eta = how == State.DONE ? 0 : -1;
    state = how;
    onCancel = null;
    for (Consumer<Job<T>> callback : callbacks) loop.execute(() -> callback.accept(this));
    callbacks.clear();
  }

  @Override
  public Job<T> onEnd(Consumer<Job<T>> callback) {
    synchronized (this) {
      if (state == State.RUNNING) {
        callbacks.add(callback);
        return this;
      }
    }
    loop.execute(() -> callback.accept(this));
    return this;
  }

  @Override
  public State state() {
    return state;
  }

  @Override
  public double progress() {
    return progress;
  }

  @Override
  public long etaMillis() {
    return eta;
  }

  @Override
  public synchronized T result() {
    return result;
  }

  @Override
  public synchronized ReplayError error() {
    return error;
  }
}
