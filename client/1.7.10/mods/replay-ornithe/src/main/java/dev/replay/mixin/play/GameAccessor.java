package dev.replay.mixin.play;

import java.util.Queue;
import java.util.concurrent.FutureTask;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Timer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Minecraft.class)
public interface GameAccessor {
  @Accessor("timer")
  Timer play$timer();
  @Accessor("timer")
  void play$timer(Timer value);

  @Accessor("isGamePaused")
  void play$paused(boolean value);

  @Accessor("scheduledTasks")
  Queue<FutureTask<?>> play$scheduledTasks();
}
