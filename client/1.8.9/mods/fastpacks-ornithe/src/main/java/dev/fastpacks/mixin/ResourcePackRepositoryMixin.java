package dev.fastpacks.mixin;

import dev.fastpacks.FastPacks;
import dev.fastpacks.pack.ExtraPacks;
import dev.fastpacks.pack.NestedPacks;
import dev.fastpacks.pack.PackKeys;
import dev.fastpacks.pack.SavedPacks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.IResourcePack;
import net.minecraft.client.resources.ResourcePackRepository;
import net.minecraft.client.resources.data.IMetadataSerializer;
import net.minecraft.client.settings.GameSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Adds the packs inside sub-folders of resourcepacks to the game's list of available packs.
 */
@Mixin(ResourcePackRepository.class)
public abstract class ResourcePackRepositoryMixin {
    @Shadow private List<ResourcePackRepository.Entry> repositoryEntriesAll;
    @Shadow private List<ResourcePackRepository.Entry> repositoryEntries;

    /**
     * Reads each pack's key once during the pack folder scan.
     *
     * <p>The game compares packs with equals, which reads the name, type and change time from disk for every comparison.
     */
    @WrapOperation(method = "updateRepositoryEntriesAll()V", at = @At(value = "INVOKE", target = "Ljava/util/List;contains(Ljava/lang/Object;)Z"), require = 0)
    private boolean fastpacks$known(List<?> list, Object entry, Operation<Boolean> original, @Share("known") LocalRef<Map<String, Integer>> known) {
        if (list != repositoryEntriesAll) return original.call(list, entry);
        try {
            if (known.get() == null) known.set(PackKeys.index(repositoryEntriesAll));
            return known.get().containsKey(String.valueOf(entry));
        } catch (Throwable t) {
            FastPacks.reportOnce("pack scan", t);
            return original.call(list, entry);
        }
    }

    @WrapOperation(method = "updateRepositoryEntriesAll()V", at = @At(value = "INVOKE", target = "Ljava/util/List;indexOf(Ljava/lang/Object;)I"), require = 0)
    private int fastpacks$position(List<?> list, Object entry, Operation<Integer> original, @Share("known") LocalRef<Map<String, Integer>> known) {
        if (list != repositoryEntriesAll) return original.call(list, entry);
        try {
            if (known.get() == null) known.set(PackKeys.index(repositoryEntriesAll));
            Integer at = known.get().get(String.valueOf(entry));
            return at == null ? -1 : at;
        } catch (Throwable t) {
            FastPacks.reportOnce("pack scan", t);
            return original.call(list, entry);
        }
    }

    @WrapOperation(method = "updateRepositoryEntriesAll()V", at = @At(value = "INVOKE", target = "Ljava/util/List;removeAll(Ljava/util/Collection;)Z"), require = 0)
    private boolean fastpacks$drop(List<?> list, Collection<?> remove, Operation<Boolean> original) {
        if (list != repositoryEntriesAll) return original.call(list, remove);
        try {
            return PackKeys.removeAll(list, remove);
        } catch (Throwable t) {
            FastPacks.reportOnce("pack scan", t);
            return original.call(list, remove);
        }
    }

    @Inject(method = "getResourcePackFiles", at = @At("RETURN"), cancellable = true, require = 0)
    private void fastpacks$nested(CallbackInfoReturnable<List<File>> cir) {
        try {
            List<File> files = new ArrayList<File>(cir.getReturnValue());
            File root = new File(Minecraft.getMinecraft().mcDataDir, "resourcepacks");
            NestedPacks.collect(root, files);
            // includes the standard launcher's packs, or one chosen from there would be lost at startup
            ExtraPacks.collect(root, files);
            cir.setReturnValue(files);
        } catch (Throwable t) {
            FastPacks.reportOnce("nested pack listing", t);
        }
    }

    /**
     * Finds a selected pack that was moved to another folder, or saved by file name only, by its file name.
     */
    @Inject(method = "<init>", at = @At("TAIL"), require = 0)
    private void fastpacks$findMoved(File root, File serverRoot, IResourcePack builtIn, IMetadataSerializer serializer, final GameSettings settings, CallbackInfo ci) {
        try {
            List<ResourcePackRepository.Entry> use = SavedPacks.select(root, settings.resourcePacks, repositoryEntriesAll,
                new SavedPacks.Names<ResourcePackRepository.Entry>() { @Override public String of(ResourcePackRepository.Entry e) { return e.getResourcePackName(); } },
                repositoryEntries,
                // like in vanilla, an incompatible pack only loads when the player chose to use it anyway
                new SavedPacks.Compatible() { @Override public boolean allows(String saved, File pack, String name) {
                    return dev.fastpacks.pack.ZipMetadata.packFormat(pack) == 1 || settings.incompatibleResourcePacks.contains(saved) || settings.incompatibleResourcePacks.contains(name);
                } });
            if (!use.equals(repositoryEntries)) { repositoryEntries.clear(); repositoryEntries.addAll(use); }
        } catch (Throwable t) {
            FastPacks.reportOnce("moved pack lookup", t);
        }
    }
}
