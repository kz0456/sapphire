package dev.customcolors.mixin;

import com.llamalad7.mixinextras.expression.Expression;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.customcolors.CustomColorsMod;
import dev.customcolors.font.FontPack;
import dev.customcolors.font.HdFontFace;
import dev.customcolors.font.HdText;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Draws and measures text with the font sheets and unicode pages of a pack, and shows no-break spaces as plain spaces.
 *
 * <p>HD sheets have fractional advances. A sheet in the game's own place is still drawn by the game, and only takes its
 * space and declared advances from the pack.
 */
@Mixin(FontRenderer.class)
public abstract class CcFontRendererMixin {
    @Shadow @Final @Mutable private ResourceLocation locationFontTexture;
    @Shadow private int[] charWidth;
    @Shadow private float posX;
    @Shadow private float posY;
    @Shadow private boolean unicodeFlag;
    @Shadow @Final private TextureManager renderEngine;

    /**
     * The vanilla sheet this renderer was created with.
     */
    @Unique private ResourceLocation customcolors$vanillaSheet;
    /**
     * The HD replacement of the pack that is in use, or null.
     */
    @Unique private HdFontFace customcolors$face;
    /**
     * The HD glyphs of the current color, which are drawn together. See {@link HdText.Batch}.
     */
    @Unique private final HdText.Batch customcolors$batch = new HdText.Batch();

    @Inject(method = "renderStringAtPos", at = @At("HEAD"), require = 0)
    private void customcolors$newString(CallbackInfo ci) {
        customcolors$batch.discard();
    }

    /**
     * Draw the pending glyphs before the color changes, before a line is drawn without texture and at the end of the
     * string.
     *
     * <p>The original calls stay in place, so that formatting codes do not box the color components.
     */
    @Inject(method = "renderStringAtPos", at = {
            @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;color(FFFF)V"),
            @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;disableTexture2D()V"),
            @At("RETURN")
    }, require = 0)
    private void customcolors$flushString(CallbackInfo ci) {
        customcolors$batch.flush(renderEngine);
    }

    /**
     * Keep the fractional advance through vanilla's cast to an integer.
     *
     * <p>This also handles the second draw of bold text.
     */
    @Expression("(float) (int) ?")
    @ModifyExpressionValue(method = "renderStringAtPos", at = @At("MIXINEXTRAS:EXPRESSION"))
    private float customcolors$advance(float rounded, @Local(index = 8) float advance) {
        HdFontFace face = customcolors$face;
        return face != null && !face.inPlace && !unicodeFlag ? advance : rounded;
    }

    @Inject(method = "renderUnicodeChar", at = @At("HEAD"))
    private void customcolors$flushBeforePage(CallbackInfoReturnable<Float> cir) {
        customcolors$batch.flush(renderEngine);
    }

    @Inject(method = "readFontTexture", at = @At("HEAD"), require = 0)
    private void customcolors$chooseSheet(CallbackInfo ci) {
        try {
            if (customcolors$vanillaSheet == null) {
                customcolors$vanillaSheet = locationFontTexture;
            }
            HdFontFace face = FontPack.prepare(customcolors$vanillaSheet);
            customcolors$face = face;
            locationFontTexture = face != null ? face.sheet : customcolors$vanillaSheet;
        } catch (Throwable t) {
            customcolors$face = null;
            if (customcolors$vanillaSheet != null) {
                locationFontTexture = customcolors$vanillaSheet;
            }
            CustomColorsMod.reportOnce("HD font", t);
        }
    }

    @Inject(method = "readFontTexture", at = @At("RETURN"), require = 0)
    private void customcolors$applyWidths(CallbackInfo ci) {
        HdFontFace face = customcolors$face;
        if (face != null) {
            face.fillWidths(charWidth);
        }
    }

    @Inject(method = "renderChar", at = @At("HEAD"), cancellable = true, require = 0)
    private void customcolors$space(char ch, boolean italic, CallbackInfoReturnable<Float> cir) {
        if (!HdText.isSpace(ch)) {
            return;
        }
        HdFontFace face = customcolors$face;
        if (face != null && !unicodeFlag) {
            if (face.inPlace) {
                // the game draws this sheet in whole units, so the space is measured in whole units too
                cir.setReturnValue((float) face.roundedSpace);
            } else {
                cir.setReturnValue(face.space);
            }
        } else if (ch != ' ') {
            cir.setReturnValue(4.0F);
        }
    }

    @Shadow
    private float renderDefaultChar(int cell, boolean italic) {
        throw new AssertionError();
    }

    /**
     * Draw a glyph of a sheet.
     *
     * <p>This redirects the call instead of using a cancellable inject, which would create an object and a boxed advance
     * for every glyph.
     */
    @Redirect(method = "renderChar",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/FontRenderer;renderDefaultChar(IZ)F"), require = 0)
    private float customcolors$glyph(FontRenderer self, int cell, boolean italic) {
        HdFontFace face = customcolors$face;
        // the game draws a sheet that is in its own place
        if (face == null || face.inPlace) {
            return renderDefaultChar(cell, italic);
        }
        try {
            return customcolors$batch.add(renderEngine, locationFontTexture, cell, italic, posX, posY, face.advance(cell));
        } catch (Throwable t) {
            CustomColorsMod.reportOnce("HD font drawing", t);
            return renderDefaultChar(cell, italic);
        }
    }

    @Inject(method = "getCharWidth", at = @At("HEAD"), cancellable = true, require = 0)
    private void customcolors$charWidth(char ch, CallbackInfoReturnable<Integer> cir) {
        if (!HdText.isSpace(ch)) {
            return;
        }
        HdFontFace face = customcolors$face;
        if (face != null && !unicodeFlag) {
            cir.setReturnValue(face.roundedSpace);
        } else if (ch != ' ') {
            cir.setReturnValue(4);
        }
    }

    @Inject(method = "getStringWidth", at = @At("HEAD"), cancellable = true, require = 0)
    private void customcolors$stringWidth(String text, CallbackInfoReturnable<Integer> cir) {
        HdFontFace face = customcolors$face;
        // the game adds up its own width table here, which has the whole advances of this sheet, and asks for the space
        if (face == null || face.inPlace || unicodeFlag) {
            return;
        }
        try {
            cir.setReturnValue(HdText.width((FontRenderer) (Object) this, face, text));
        } catch (Throwable t) {
            CustomColorsMod.reportOnce("HD font measuring", t);
        }
    }

    @Inject(method = "getUnicodePageLocation", at = @At("HEAD"), cancellable = true, require = 0)
    private void customcolors$page(int page, CallbackInfoReturnable<ResourceLocation> cir) {
        try {
            ResourceLocation loc = FontPack.unicodePage(page);
            if (loc != null) {
                cir.setReturnValue(loc);
            }
        } catch (Throwable t) {
            CustomColorsMod.reportOnce("unicode page", t);
        }
    }

    @ModifyVariable(method = "renderStringAtPos", at = @At("HEAD"), argsOnly = true, require = 0)
    private String customcolors$drawPlainSpaces(String text) {
        return HdText.plainSpaces(text);
    }

    @ModifyVariable(method = "getStringWidth", at = @At("HEAD"), argsOnly = true, require = 0)
    private String customcolors$measurePlainSpaces(String text) {
        return HdText.plainSpaces(text);
    }
}
