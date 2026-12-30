package dev.sui.font;

import dev.sui.Sui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

public final class SapphireFontRenderer {
    private static final int COUNT=256; private final ResourceLocation source; private final float requestedSize;
    private final Glyph[] glyphs=new Glyph[COUNT];

    /**
     * The letters beyond the first 256, by their high byte.
     *
     * <p>Added to the atlas the first time a text needs them.
     */
    private final Glyph[][] more=new Glyph[256][]; private final StringBuilder added=new StringBuilder(); private final java.util.BitSet missing=new java.util.BitSet();
    private AtlasPacker packer; private int atlasSize,language=-1; private Font main;
    private DynamicTexture texture; private int lineHeight=10;

    /**
     * The multiplier the atlas was built for.
     *
     * <p>Glyphs are rasterized at size x built, so that text stays sharp when the GUI scale magnifies it.
     */
    private int built; private boolean failed;
    private int cacheW,cacheH,cacheGui,cacheM=2;
    private final int fixedRasterScale;
    private final Map<String,Integer> widthCache=new HashMap<String,Integer>(512);
    public SapphireFontRenderer(ResourceLocation source,float size){this(source, size, 0);}
    SapphireFontRenderer(ResourceLocation source, float size, int fixedRasterScale) {
        this.source = source;
        this.requestedSize = size;
        this.fixedRasterScale = fixedRasterScale;
    }
    private int rasterScale(){
        if (fixedRasterScale > 0) return fixedRasterScale;
        Minecraft mc=Minecraft.getMinecraft();int w=mc.displayWidth,h=mc.displayHeight,gui=mc.gameSettings.guiScale;
        if(w!=cacheW||h!=cacheH||gui!=cacheGui){cacheW=w;cacheH=h;cacheGui=gui;cacheM=Math.max(1,Math.min(4,new ScaledResolution(mc).getScaleFactor()));}
        return cacheM;
    }
    private void ensure(){
        if(failed)return;int m=rasterScale(),words=dev.sapphire.text.T.generation();if(texture!=null&&m==built&&words==language)return;
        // another language has another face for the same characters
        if(words!=language){language=words;added.setLength(0);missing.clear();atlasSize=0;}
        try{release();build(m);}catch(Throwable error){failed=true;Sui.reportOnce("font atlas "+source,error);}
    }

    /**
     * Deletes the atlas and every display list compiled from it.
     */
    private void release(){
        if(texture!=null){GlStateManager.deleteTexture(texture.getGlTextureId());texture=null;}
        for(ListEntry e:lists.values())GL11.glDeleteLists(e.id,1);
        lists.clear();seen.clear();widthCache.clear();lastText=null;java.util.Arrays.fill(more,null);
    }
    private void build(int scale) throws Exception {
        Font font;
        try (InputStream in = Minecraft.getMinecraft().getResourceManager().getResource(source).getInputStream()) {
            font = Font.createFont(Font.TRUETYPE_FONT, in).deriveFont(requestedSize * scale);
        }
        Graphics2D measuring = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics();
        FontMetrics metrics;
        try {
            configureFont(measuring, font);
            metrics = measuring.getFontMetrics();
        } finally {
            measuring.dispose();
        }

        int atlas = Math.max(256, atlasSize);
        int[][] positions = new int[COUNT][];
        while (!packGlyphs(metrics, atlas, positions)) {
            if (atlas == 4096) throw new IllegalArgumentException("Font exceeds the glyph atlas limit: " + source);
            atlas *= 2;
        }
        atlasSize = atlas;
        main = font;

        BufferedImage image = new BufferedImage(atlas, atlas, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            // transparent white keeps linear filtering from darkening the edges of letters
            graphics.setComposite(AlphaComposite.Src);
            graphics.setColor(new Color(255, 255, 255, 0));
            graphics.fillRect(0, 0, atlas, atlas);
            graphics.setComposite(AlphaComposite.SrcOver);
            graphics.setColor(Color.WHITE);
            configureFont(graphics, font);
            for (int i = 0; i < COUNT; i++) {
                int advance = Math.max(1, metrics.charWidth((char) i));
                int x = positions[i][0], y = positions[i][1];
                graphics.drawString(String.valueOf((char) i), x + 1, y + metrics.getAscent());
                glyphs[i] = new Glyph(x, y, advance + 2, metrics.getHeight(), advance, atlas, scale);
                glyphs[i].ink(font, graphics, (char) i, scale);
            }
        } finally {
            graphics.dispose();
        }
        // middle of the capital band below the cell top
        // labels center on capitals, so a row of labels shares one baseline whether or not their letters descend
        java.awt.geom.Rectangle2D cap = font.createGlyphVector(new java.awt.font.FontRenderContext(null, true, true), "H").getVisualBounds();
        capMiddle = (float) ((metrics.getAscent() + cap.getY() + cap.getHeight() / 2) / scale);
        capHeight = (float) (cap.getHeight() / scale);
        texture = new DynamicTexture(image);
        built = scale;
        lineHeight = (int) Math.ceil(metrics.getHeight() / (float) scale);
        GlStateManager.bindTexture(texture.getGlTextureId());
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        String again = added.toString();
        added.setLength(0);
        for (int i = 0; i < again.length(); i++) add(again.charAt(i));
    }

    private boolean packGlyphs(FontMetrics metrics, int size, int[][] positions) {
        packer = new AtlasPacker(size, size, 1);
        for (int i = 0; i < positions.length; i++) {
            int advance = Math.max(1, metrics.charWidth((char) i));
            positions[i] = packer.place(advance + 2, metrics.getHeight());
            if (positions[i] == null) return false;
        }
        return true;
    }

    private static void configureFont(Graphics2D graphics, Font font) {
        graphics.setFont(font);
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
    }

    /**
     * Adds a letter to the atlas.
     *
     * @return False when no face has it.
     */
    private boolean add(char c) {
        boolean bold = source.getResourcePath().endsWith("geist-b.ttf");
        Font face = Faces.find(c, main, bold, requestedSize * built);
        if (face == null) { missing.set(c); return false; }
        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D measuring = probe.createGraphics();
        int advance, height, ascent;
        try {
            configureFont(measuring, main);
            height = measuring.getFontMetrics().getHeight();
            ascent = measuring.getFontMetrics().getAscent();
            configureFont(measuring, face);
            advance = Math.max(1, measuring.getFontMetrics().charWidth(c));
        } finally {
            measuring.dispose();
        }
        int[] at = packer.place(advance + 2, height);
        if (at == null) {
            if (atlasSize >= 4096) { missing.set(c); return false; }
            atlasSize *= 2;
            added.append(c);
            int scale = built;
            release();
            try { build(scale); } catch (Exception error) { failed = true; Sui.reportOnce("font atlas " + source, error); }
            return !failed && !missing.get(c);
        }
        BufferedImage cell = new BufferedImage(advance + 2, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D pen = cell.createGraphics();
        Glyph glyph = new Glyph(at[0], at[1], advance + 2, height, advance, atlasSize, built);
        try {
            pen.setComposite(AlphaComposite.Src);
            pen.setColor(new Color(255, 255, 255, 0));
            pen.fillRect(0, 0, advance + 2, height);
            pen.setComposite(AlphaComposite.SrcOver);
            pen.setColor(Color.WHITE);
            configureFont(pen, face);
            // every face stands on Geist's baseline
            pen.drawString(String.valueOf(c), 1, ascent);
            glyph.ink(face, pen, c, built);
        } finally {
            pen.dispose();
        }
        net.minecraft.client.renderer.texture.TextureUtil.uploadTextureImageSub(texture.getGlTextureId(), cell, at[0], at[1], true, false);
        if (more[c >> 8] == null) more[c >> 8] = new Glyph[256];
        more[c >> 8][c & 255] = glyph;
        added.append(c);
        return true;
    }
    private Glyph glyph(char c) {
        if (c < COUNT) return glyphs[c];
        Glyph[] page = more[c >> 8];
        return page == null ? null : page[c & 255];
    }

    public static volatile boolean minecraft;

    private boolean vanilla(String text) {
        if (Minecraft.getMinecraft().fontRendererObj == null) return false;
        if (minecraft) return true;
        ensure();
        return failed || !drawable(text);
    }

    /**
     * Whether every letter is in the atlas, or can be added to it.
     *
     * <p>Any other text is left to the game's font.
     */
    public boolean drawable(String text) {
        ensure();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= COUNT && glyph(c) == null && (missing.get(c) || !add(c))) return false;
        }
        return true;
    }

    private int vanillaScale(){return requestedSize>=15?2:1;}
    private String vanillaText(String text){return source.getResourcePath().endsWith("geist-b.ttf")?"§l"+text:text;}
    private float drawVanilla(String text,float x,float y,int color,boolean shadow){
        net.minecraft.client.gui.FontRenderer f=Minecraft.getMinecraft().fontRendererObj;int s=vanillaScale();
        float px = hudPixels > 0 ? snap(x) : Math.round(x);
        float py = hudPixels > 0 ? snap(y) : Math.round(y);
        GlStateManager.pushMatrix();GlStateManager.translate(px,py,0);if(s!=1)GlStateManager.scale(s,s,1);
        float end;
        try{end=shadow?f.drawStringWithShadow(vanillaText(text),0,0,color):f.drawString(vanillaText(text),0,0,color,false);}
        finally{GlStateManager.popMatrix();GlStateManager.color(1,1,1,1);}
        return px+end*s;
    }
    public float drawString(String text,float x,float y,int color){color=dev.sui.sapphire.Gfx.veiled(color);if(color>>>24==0&&dev.sui.sapphire.Gfx.veil<1)return x;if(text!=null&&!text.isEmpty()&&vanilla(text))return drawVanilla(text,x,y,color,false);return draw(text,x,y,color,false);}
    public float drawStringWithShadow(String text,float x,float y,int color){color=dev.sui.sapphire.Gfx.veiled(color);if(color>>>24==0&&dev.sui.sapphire.Gfx.veil<1)return x;if(text!=null&&!text.isEmpty()&&vanilla(text))return drawVanilla(text,x,y,color,true);return draw(text,x,y,color,true);}
    public float drawCentered(String text,float center,float y,int color){return drawString(text,center-inkMiddle(text),y,color);}
    public float drawCenteredWithShadow(String text,float center,float y,int color){return drawStringWithShadow(text,center-inkMiddle(text),y,color);}
    private float capMiddle=4.5f,capHeight=7;

    /**
     * Returns the height of the capitals.
     */
    public float capHeight(){ensure();return capHeight;}

    /**
     * Returns the distance from the x passed to drawString to the visible middle of the letters.
     *
     * <p>Half of getStringWidth differs, as that is rounded up and counts the empty edges of the first and last letter.
     */
    public float inkMiddle(String text){float[] ink=ink(text);return (ink[0]+ink[1])/2;}

    /**
     * Returns where the shapes of the letters start and end, from the x passed to drawString.
     */
    public float[] ink(String text){
        if(vanilla(text))return new float[]{0,getStringWidth(text)-vanillaScale()};
        ensure();float pen=0,left=Float.NaN,right=0;
        for(int i=0;i<text.length();i++){
            char c=text.charAt(i);if(c=='\u00a7'&&i+1<text.length()){i++;continue;}Glyph g=glyph(c);if(g==null)continue;
            if(c!=' '){if(Float.isNaN(left))left=pen+g.left;right=pen+g.right;}
            pen+=g.adv2;
        }
        return Float.isNaN(left)?new float[]{0,pen}:new float[]{left,right};
    }

    /**
     * Returns the top right corner of the last letter's shape: how far right of the x passed to drawString, and how far
     * above the middle of the capitals.
     */
    public float[] lastCorner(String text){
        float right=ink(text)[1];
        if(vanilla(text))return new float[]{right,3.5f*vanillaScale()};
        for(int i=text.length()-1;i>=0;i--){Glyph g=glyph(text.charAt(i));if(g!=null&&text.charAt(i)!=' ')return new float[]{right,-g.top-capHeight/2};}
        return new float[]{right,capHeight/2};
    }

    /**
     * Returns the distance from the y passed to drawString to the middle of the capitals.
     */
    public float capMiddle(String text){if(text!=null&&vanilla(text))return 3.5f*vanillaScale();ensure();return capMiddle;}

    /**
     * Rounds a GUI coordinate to the nearest framebuffer pixel, so that glyphs are not resampled between pixels.
     */
    public static float snap(float v) {
        float density = pixelScale(), origin = hudPixels > 0 ? hudPadding : 0;
        return Math.round((v + origin) * density) / density - origin;
    }
    private static int snapW,snapH,snapGui=-1,snapScale=1;

    /**
     * The device pixels per scaled HUD unit and the origin of the text inside its box.
     */
    public static float hudPixels, hudPadding;
    private static float pixelScale(){
        if(hudPixels>0)return hudPixels;
        Minecraft mc=Minecraft.getMinecraft();
        if(mc.displayWidth!=snapW||mc.displayHeight!=snapH||mc.gameSettings.guiScale!=snapGui){
            snapW=mc.displayWidth;snapH=mc.displayHeight;snapGui=mc.gameSettings.guiScale;
            snapScale=Math.max(1,new ScaledResolution(mc).getScaleFactor());
        }
        return snapScale;
    }

    /**
     * Draws text with its capitals centered in the height of the box and its width centered on {@code center}.
     */
    public float drawLabel(String text,float center,float boxY,float boxH,int color){
        if(text==null||text.isEmpty())return center;
        return drawString(text,snap(center-inkMiddle(text)),snap(boxY+boxH/2f-capMiddle(text)),color);
    }

    /**
     * Draws text from {@code x} with its capitals centered in the height of the box.
     */
    public float drawInBox(String text,float x,float boxY,float boxH,int color){
        if(text==null||text.isEmpty())return x;
        return drawString(text,snap(x),snap(boxY+boxH/2f-capMiddle(text)),color);
    }
    public float drawLabelWithShadow(String text,float center,float boxY,float boxH,int color){
        if(text==null||text.isEmpty())return center;
        return drawStringWithShadow(text,snap(center-inkMiddle(text)),snap(boxY+boxH/2f-capMiddle(text)),color);
    }

    /**
     * The multiplier for HUD text shown larger than its own atlas, up to a scale of 5 at two pixels a unit.
     */
    private static final int LARGE=12;
    private SapphireFontRenderer large;
    private float draw(String text,float x,float y,int baseColor,boolean shadow){
        if(text==null||text.isEmpty())return x;
        if(fixedRasterScale>0&&fixedRasterScale<LARGE&&hudPixels>fixedRasterScale){
            if(large==null)large=new SapphireFontRenderer(source,requestedSize,LARGE);
            if(!large.vanilla(text))return large.draw(text,x,y,baseColor,shadow);
        }
        // the game drops anything under 10% opacity, which removes the soft edges of letters and the start and end of
        // fades
        dev.sui.sapphire.Gfx.blendOver();GlStateManager.disableAlpha();
        try{return drawText(text,x,y,baseColor,shadow);}finally{GlStateManager.enableAlpha();dev.sui.sapphire.Gfx.blend();}
    }
    private float drawText(String text,float x,float y,int baseColor,boolean shadow){
        ensure();if(texture==null)return x;x=snap(x);y=snap(y);
        GlStateManager.enableBlend();GlStateManager.enableTexture2D();GlStateManager.bindTexture(texture.getGlTextureId());
        if(listsOk){
            try{
                // HUD text barely changes between frames, so its quads are compiled into a display list and replayed at
                // (x, y)
                String key=(shadow?"s":"n")+baseColor+'|'+text;ListEntry e=lists.get(key);
                if(e==null){
                    // compiled the second time it is drawn, as text or a color that changes every frame would upload a
                    // mesh each time
                    // and push the steady labels out of the cache
                    if(seen.put(key,Boolean.TRUE)==null)return drawImmediate(text,x,y,baseColor,shadow);
                    seen.remove(key);e=compile(text,baseColor,shadow);lists.put(key,e);
                }
                GlStateManager.pushMatrix();GlStateManager.translate(x,y,0);GL11.glCallList(e.id);GlStateManager.popMatrix();
                // the list's vertex colors change GL's current color without the state cache knowing
                GlStateManager.resetColor();GlStateManager.color(1,1,1,1);return x+e.width;
            }catch(Throwable error){listsOk=false;Sui.reportOnce("font display lists (switched to immediate drawing)",error);}
        }
        return drawImmediate(text,x,y,baseColor,shadow);
    }
    private static final class ListEntry{final int id;final float width;ListEntry(int id,float width){this.id=id;this.width=width;}}
    private boolean listsOk=true;
    private final LinkedHashMap<String,ListEntry> lists=new LinkedHashMap<String,ListEntry>(256,.75f,true){@Override protected boolean removeEldestEntry(Map.Entry<String,ListEntry> e){if(size()>192){GL11.glDeleteLists(e.getValue().id,1);return true;}return false;}};

    /**
     * The keys that were drawn once and are not compiled yet.
     */
    private final LinkedHashMap<String,Boolean> seen=new LinkedHashMap<String,Boolean>(256,.75f,true){@Override protected boolean removeEldestEntry(Map.Entry<String,Boolean> e){return size()>256;}};
    private ListEntry compile(String text,int baseColor,boolean shadow){
        int id=GL11.glGenLists(1);float end;
        GL11.glNewList(id,GL11.GL_COMPILE);
        try{
            WorldRenderer wr=Tessellator.getInstance().getWorldRenderer();wr.begin(GL11.GL_QUADS,DefaultVertexFormats.POSITION_TEX_COLOR);
            if(shadow)emit(wr,text,1,1,(baseColor&0xFF000000)|((baseColor&0xFCFCFC)>>2),true);
            end=emit(wr,text,0,0,baseColor,false);
            Tessellator.getInstance().draw();
        }finally{GL11.glEndList();}
        return new ListEntry(id,end);
    }
    private float drawImmediate(String text,float x,float y,int baseColor,boolean shadow){
        WorldRenderer wr=Tessellator.getInstance().getWorldRenderer();wr.begin(GL11.GL_QUADS,DefaultVertexFormats.POSITION_TEX_COLOR);
        // shadow and text share one draw call, with the shadow first so that the text lands on top
        if(shadow)emit(wr,text,x+1,y+1,(baseColor&0xFF000000)|((baseColor&0xFCFCFC)>>2),true);
        float end=emit(wr,text,x,y,baseColor,false);
        Tessellator.getInstance().draw();GlStateManager.resetColor();GlStateManager.color(1,1,1,1);return end;
    }
    private float emit(WorldRenderer wr,String text,float x,float y,int baseColor,boolean flat){
        float cursor=x;int color=baseColor;int a=color>>>24&255;if(a==0)a=255;int r=color>>>16&255,gr=color>>>8&255,b=color&255;
        for(int i=0,n=text.length();i<n;i++){
            char c=text.charAt(i);if(c=='§'&&i+1<n){i++;if(!flat){color=formatColor(text.charAt(i),baseColor);a=color>>>24&255;if(a==0)a=255;r=color>>>16&255;gr=color>>>8&255;b=color&255;}continue;}Glyph q=glyph(c);if(q==null)continue;
            float x2=cursor+q.w2,y2=y+q.h2;
            wr.pos(cursor,y,0).tex(q.u,q.v).color(r,gr,b,a).endVertex();wr.pos(cursor,y2,0).tex(q.u,q.v2).color(r,gr,b,a).endVertex();wr.pos(x2,y2,0).tex(q.u2,q.v2).color(r,gr,b,a).endVertex();wr.pos(x2,y,0).tex(q.u2,q.v).color(r,gr,b,a).endVertex();cursor+=q.adv2;
        }
        return cursor;
    }
    private String lastText;private int lastWidth;
    public int getStringWidth(String text){if(text==null)return 0;if(vanilla(text))return Minecraft.getMinecraft().fontRendererObj.getStringWidth(vanillaText(text))*vanillaScale();if(text==lastText)return lastWidth;int w=measure(text);lastText=text;lastWidth=w;return w;}
    private int measure(String text){Integer cached=widthCache.get(text);if(cached!=null)return cached;ensure();int width=0;for(int i=0;i<text.length();i++){char c=text.charAt(i);if(c=='\u00a7'&&i+1<text.length()){i++;continue;}Glyph g=glyph(c);if(g!=null)width+=g.advance;}width=(int)Math.ceil(width/(float)built);if(widthCache.size()>1024)widthCache.clear();widthCache.put(text,width);return width;}
    public int lineHeight(){if(vanilla(""))return Minecraft.getMinecraft().fontRendererObj.FONT_HEIGHT*vanillaScale();ensure();return lineHeight;}
    private static int formatColor(char c,int fallback){int i="0123456789abcdef".indexOf(Character.toLowerCase(c));if(i<0)return c=='r'?fallback:fallback;int dark=(i>>3)*85,r=(i>>2&1)*170+dark,g=(i>>1&1)*170+dark,b=(i&1)*170+dark;if(i==6)r+=85;return (fallback&0xFF000000)|(r<<16)|(g<<8)|b;}
    private static final class Glyph{final int x,y,w,h,advance;final float u,v,u2,v2,w2,h2,adv2;

        /**
         * Where the letter's shape starts and ends from the pen, and how far its top is from the baseline, where up is
         * negative.
         *
         * <p>It is drawn one pixel into its cell.
         */
        float left,right,top;
        void ink(Font font,Graphics2D graphics,char c,int m){
            java.awt.geom.Rectangle2D ink=font.createGlyphVector(graphics.getFontRenderContext(),new char[]{c}).getVisualBounds();
            left=ink.isEmpty()?0:(float)(1+ink.getX())/m;right=ink.isEmpty()?advance/(float)m:(float)(1+ink.getMaxX())/m;top=ink.isEmpty()?0:(float)ink.getY()/m;
        }
        Glyph(int x,int y,int w,int h,int advance,int atlas,int m){this.x=x;this.y=y;this.w=w;this.h=h;this.advance=advance;u=x/(float)atlas;v=y/(float)atlas;u2=(x+w)/(float)atlas;v2=(y+h)/(float)atlas;w2=w/(float)m;h2=h/(float)m;adv2=advance/(float)m;}}
}
