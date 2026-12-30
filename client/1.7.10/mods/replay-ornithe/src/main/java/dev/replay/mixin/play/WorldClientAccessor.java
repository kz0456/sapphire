package dev.replay.mixin.play;

import java.util.Set;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(WorldClient.class)
public interface WorldClientAccessor {
  @Accessor("entityList")
  Set<Entity> play$entityList();

  @Accessor("entitySpawnQueue")
  Set<Entity> play$entitySpawnQueue();
}
