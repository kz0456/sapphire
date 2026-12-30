package dev.sui.feature.hurttint;

/**
 * Stores details of the latest hurt. Added to every living entity by a mixin.
 *
 * <p>This includes the kind of the hurt and when it, and the latest critical hit sparkle, arrived. Stamps hold
 * {@code ticksExisted + 1} so that 0 can mean "never" (fields start at 0).
 */
public interface HurtRecord {
  int sui$hurtKind();

  void sui$setHurtKind(int kind);

  int sui$hurtStamp();

  void sui$setHurtStamp(int stamp);

  int sui$critStamp();

  void sui$setCritStamp(int stamp);
}
