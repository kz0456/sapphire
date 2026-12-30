package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sui.Sui;
import java.util.IdentityHashMap;
import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.util.IChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Caches the formatted text of chat lines.
 *
 * <p>{@code drawChat} calls {@code getFormattedText} for every visible line in every frame, which copies and walks the
 * whole component tree. Trimmed chat lines are created once and never changed, so the result is cached per instance. A
 * cheap fingerprint of the sibling count and style protects against changes in place.
 */
@Mixin(GuiNewChat.class)
public abstract class GuiNewChatMixin {
    private static final int SUI_CAP = 512;
    private static final IdentityHashMap<IChatComponent, Object[]> SUI_CACHE = new IdentityHashMap<IChatComponent, Object[]>();
    private static boolean sui$failed;

    @WrapOperation(method = "drawChat",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/IChatComponent;getFormattedText()Ljava/lang/String;"),
            require = 0)
    private String sui$cachedFormattedText(IChatComponent component, Operation<String> original) {
        if (sui$failed || component == null) return original.call(component);
        try {
            int siblings = component.getSiblings().size();
            Object style = component.getChatStyle();
            Object[] hit = SUI_CACHE.get(component);
            if (hit != null && ((Integer) hit[0]).intValue() == siblings && hit[1] == style) return (String) hit[2];
            String text = original.call(component);
            if (SUI_CACHE.size() >= SUI_CAP) SUI_CACHE.clear();
            SUI_CACHE.put(component, new Object[] { Integer.valueOf(siblings), style, text });
            return text;
        } catch (Throwable error) {
            sui$failed = true;
            Sui.reportOnce("chat formatted-text cache", error);
            return original.call(component);
        }
    }
}
