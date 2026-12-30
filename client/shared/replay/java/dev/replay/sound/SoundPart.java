package dev.replay.sound;

import dev.replay.adapter.Adapters;
import dev.replay.engine.EngineContext;
import dev.replay.engine.Part;

/**
 * The part for the sound of exports and the microphone track.
 */
public final class SoundPart implements Part {
  private VoicePlayerImpl voices;

  @Override
  public void start(EngineContext context) {
    voices = new VoicePlayerImpl();
    context.provide(VoicePlayer.class, voices);
    if (Adapters.sound != null) context.provide(SoundRecorder.class, new SoundRecorderImpl(context));
  }

  @Override
  public void shutdown() {
    voices.stop();
  }
}
