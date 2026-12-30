package dev.sui.mixin;

import dev.sui.config.FontResources;
import java.util.List;
import java.util.Optional;
import net.ornithemc.osl.core.api.util.NamespacedIdentifier;
import net.ornithemc.osl.core.api.util.function.IOSupplier;
import net.ornithemc.osl.resource.loader.api.resource.Resource;
import net.ornithemc.osl.resource.loader.api.resource.ResourceMetadata;
import net.ornithemc.osl.resource.loader.api.resource.ResourceType;
import net.ornithemc.osl.resource.loader.api.resource.pack.ResourcePack;
import net.ornithemc.osl.resource.loader.impl.resource.LazyResource;
import net.ornithemc.osl.resource.loader.impl.resource.manager.FallbackResourceManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Applies the font resources again whenever the packs change, as OSL creates a new manager per namespace.
 */
@Mixin(value = FallbackResourceManager.class, remap = false)
public abstract class FontResourcesMixin {
  @Shadow @Final private List<ResourcePack> fallbacks;
  @Shadow @Final private ResourceType type;
  @Shadow private IOSupplier<ResourceMetadata> findResourceMetadata(NamespacedIdentifier location, int index) {
    throw new AssertionError();
  }
  @Unique private FontResources sui$fonts;

  @Inject(method = "getResource(Lnet/ornithemc/osl/core/api/util/NamespacedIdentifier;)Ljava/util/Optional;",
      at = @At("HEAD"), cancellable = true)
  private void sui$fontResource(NamespacedIdentifier location, CallbackInfoReturnable<Optional<Resource>> cir) {
    if (type != ResourceType.CLIENT_ASSETS || !"minecraft".equals(location.namespace())
        || !FontResources.handles(location.identifier())) return;
    if (sui$fonts == null) sui$fonts = new FontResources(fallbacks);
    FontResources.File file = sui$fonts.resolve(location.identifier());
    if (file == null) {
      cir.setReturnValue(Optional.empty());
    } else {
      IOSupplier<ResourceMetadata> metadata = findResourceMetadata(file.location, file.index);
      cir.setReturnValue(Optional.of(new LazyResource(fallbacks.get(file.index).getName(), location, file.open, () -> {
        try {
          return metadata.get();
        } catch (java.io.IOException | RuntimeException malformed) {
          return ResourceMetadata.EMPTY;
        }
      })));
    }
  }
}
