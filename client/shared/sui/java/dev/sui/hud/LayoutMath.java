package dev.sui.hud;

/**
 * Calculates where a HUD box sits and how the HUD editor moves and resizes it.
 *
 * <p>Everything is in HUD units, see {@link HudSpace}. The order of the calculations and the float and double steps must
 * be kept, so that a box always lands on the same device pixel.
 */
public final class LayoutMath {
    /**
     * The gap between an anchored box and the edge of the screen, and how far the two bottom center anchors reach past
     * the middle, both at a scale of 1.
     */
    public static final float EDGE=2,REACH=30;


    /**
     * A box as the layout sees it.
     */
    public static final class Box {
        public Anchor anchor;
        public float offsetX,offsetY,width,height;

        /**
         * The scale the box is drawn at.
         *
         * <p>For a box that follows the GUI scale, this is its own scale times the GUI units per HUD unit.
         */
        public float scale=1;

        /**
         * The size of the screen the box anchors to, and a shift of its row before scaling, which is used by the boss
         * bar.
         */
        public double areaWidth,areaHeight,shiftY;

        /**
         * Whether the box is laid out on whole units before scaling, as the game does for its own HUD.
         *
         * <p>Used by boxes that follow the GUI scale.
         */
        public boolean whole;

        public Box(){ }
        public Box(Anchor anchor,float offsetX,float offsetY,float width,float height,float scale,double areaWidth,double areaHeight){
            this.anchor=anchor;this.offsetX=offsetX;this.offsetY=offsetY;this.width=width;this.height=height;this.scale=scale;
            this.areaWidth=areaWidth;this.areaHeight=areaHeight;
        }

        /**
         * Returns the position before scaling.
         *
         * <p>The gap to the edge and the reach at the bottom center grow with the scale, but the offset does not.
         */
        public double preX(){return originX(anchor,areaWidth/(double)scale,width)+(double)(offsetX/scale);}
        public double preY(){return originY(anchor,areaHeight/(double)scale,height)+(double)(offsetY/scale)+shiftY;}

        /**
         * Returns the left edge without rounding, which is what the editor moves and compares.
         */
        public float x(){return (float)(preX()*(double)scale);}
        public float y(){return (float)(preY()*(double)scale);}
        public float w(){return width*scale;}
        public float h(){return height*scale;}

        /**
         * Returns the left edge on whole device pixels.
         *
         * <p>Vanilla HUD parts keep the game's layout in whole units.
         */
        private float drawnX(int density) {
            return whole ? (float) Math.floor(preX() + 0.01) * scale : pixel(x(), density);
        }
        private float drawnY(int density) {
            return whole ? (float) Math.floor(preY() + 0.01) * scale : pixel(y(), density);
        }
        public float[] drawn(int density) {
            return new float[]{drawnX(density), drawnY(density)};
        }

        /**
         * Returns only a coordinate, as rendering needs nothing else.
         *
         * <p>The editor can still change its own array of bounds.
         */
        public float screenX(HudSpace space) {
            return placed(drawnX(space.density), w(), space.width, space.density);
        }
        public float screenY(HudSpace space) {
            return placed(drawnY(space.density), h(), space.height, space.density);
        }
        private float placed(float origin, float size, double extent, int density) {
            float at = onScreen(origin, size, extent);
            // limiting to the far edge can put an otherwise aligned origin between two pixels
            if (!whole && at != origin) return (float) Math.floor(at * density) / density;
            return at;
        }
        public float[] drawnBounds(HudSpace space) {
            return new float[]{screenX(space), screenY(space), w(), h()};
        }

        /**
         * Returns the point that stays in place while the box is scaled.
         *
         * <p>This is the corner, middle of an edge or center of the screen it is anchored to.
         */
        public float pivotX(){return (float)(preX()*(double)scale-rateX(anchor,width)*(double)scale);}
        public float pivotY(){return (float)(preY()*(double)scale-rateY(anchor,height)*(double)scale);}
    }

    static double originX(Anchor anchor,double screen,double width){
        switch(anchor){
            case TOP_LEFT: case CENTER_LEFT: case BOTTOM_LEFT: return EDGE;
            case TOP_CENTER: case CENTER: case BOTTOM_CENTER: return screen/2.0-width/2.0;
            case BOTTOM_CENTER_LEFT: return screen/2.0-width+REACH;
            case BOTTOM_CENTER_RIGHT: return screen/2.0-REACH;
            default: return screen-width-EDGE;
        }
    }
    static double originY(Anchor anchor,double screen,double height){
        switch(anchor){
            case TOP_LEFT: case TOP_CENTER: case TOP_RIGHT: return EDGE;
            case CENTER_LEFT: case CENTER: case CENTER_RIGHT: return screen/2.0-height/2.0;
            default: return screen-height-EDGE;
        }
    }

    /**
     * Returns the distance from the anchor point to the left edge of the box, per unit of scale.
     */
    static double rateX(Anchor anchor,double width){
        switch(anchor){
            case TOP_LEFT: case CENTER_LEFT: case BOTTOM_LEFT: return EDGE;
            case TOP_CENTER: case CENTER: case BOTTOM_CENTER: return -width/2.0;
            case BOTTOM_CENTER_LEFT: return REACH-width;
            case BOTTOM_CENTER_RIGHT: return -REACH;
            default: return -width-EDGE;
        }
    }
    static double rateY(Anchor anchor,double height){
        switch(anchor){
            case TOP_LEFT: case TOP_CENTER: case TOP_RIGHT: return EDGE;
            case CENTER_LEFT: case CENTER: case CENTER_RIGHT: return -height/2.0;
            default: return -height-EDGE;
        }
    }

    /**
     * Returns a coordinate on the grid of device pixels.
     */
    public static float pixel(float value,int density){return (float)Math.round(value*(float)density)/(float)density;}

    /**
     * Returns a box as {@code {x, y, w, h}}, moved to be on the screen.
     *
     * <p>A box placed by the editor always is, but an offset saved in a larger window may point past the edge.
     */
    public static float[] onScreen(float x,float y,float w,float h,double screenWidth,double screenHeight){
        return new float[]{onScreen(x, w, screenWidth), onScreen(y, h, screenHeight), w, h};
    }
    private static float onScreen(float origin, float size, double extent) {
        return clamp(origin, 0, (float) Math.max(0, extent - size));
    }

    /**
     * Returns a box as it is drawn at one device pixel per unit, as {@code {x, y, w, h}} and kept on the screen.
     */
    public static float[] bounds(Anchor anchor,float offsetX,float offsetY,float width,float height,float scale,float screenWidth,float screenHeight) {
        Box b=new Box(anchor,offsetX,offsetY,width,height,scale,screenWidth,screenHeight);
        float[] at=b.drawn(1);
        return onScreen(at[0],at[1],b.w(),b.h(),screenWidth,screenHeight);
    }

    /**
     * Returns the anchor for a point, which is the third of the screen it is in, both across and down.
     *
     * <p>The bottom middle third is split into {@code BOTTOM_CENTER_LEFT} and {@code BOTTOM_CENTER_RIGHT}, so that a box
     * beside the hotbar grows away from it.
     */
    public static Anchor region(double x,double y,double screenWidth,double screenHeight) {
        if(x<screenWidth/3.0&&y<screenHeight/3.0)return Anchor.TOP_LEFT;
        if(x>screenWidth/3.0*2.0&&y<screenHeight/3.0)return Anchor.TOP_RIGHT;
        if(y<screenHeight/3.0)return Anchor.TOP_CENTER;
        if(x<screenWidth/3.0&&y<screenHeight/3.0*2.0)return Anchor.CENTER_LEFT;
        if(x>screenWidth/3.0*2.0&&y<screenHeight/3.0*2.0)return Anchor.CENTER_RIGHT;
        if(y<screenHeight/3.0*2.0)return Anchor.CENTER;
        if(x<screenWidth/3.0)return Anchor.BOTTOM_LEFT;
        if(x<screenWidth/3.0*2.0)return x>screenWidth/3.0+screenWidth/6.0?Anchor.BOTTOM_CENTER_RIGHT:Anchor.BOTTOM_CENTER_LEFT;
        return Anchor.BOTTOM_RIGHT;
    }

    /**
     * Anchor the box to the region its center is in while keeping it in place. Used after a drag.
     *
     * @return False if the anchor stays the same.
     */
    public static boolean reanchor(Box b,double screenWidth,double screenHeight){
        Anchor target=region((double)(b.x()+b.w()/2.0f),(double)(b.y()+b.h()/2.0f),screenWidth,screenHeight);
        if(target==b.anchor)return false;
        float x=b.x(),y=b.y();
        b.anchor=target;
        float nx=b.offsetX+(x-b.x()),ny=b.offsetY+(y-b.y());
        b.offsetX=nx;b.offsetY=ny;
        return true;
    }

    /**
     * Move the box for one step of a drag, where {@code offsetX} and {@code offsetY} are the offset the pointer asks
     * for.
     *
     * <p>Within 4 units of the edge of the screen, the box is put 2 units from it (half a unit less at the right edge) and
     * no longer snaps on that axis. With a {@code pointer} region, which is a drag with the left button, the center of
     * the box snaps to the center lines of the screen within 5 units if the pointer is in a middle region, and its
     * edges snap to those of the nearest other box within 2. {@code others} is every box in the editor in its order,
     * and may contain {@code b}.
     */
    public static void drag(Box b,float offsetX,float offsetY,float screenWidth,float screenHeight,Anchor pointer,java.util.List<Box> others){
        float f8=offsetX,f9=offsetY;
        float f12=f8-b.offsetX+b.x(),f13=f9-b.offsetY+b.y();
        boolean freeX=true,freeY=true;
        if(f12<=4.0f){f8+=2.0f-f12;freeX=false;}
        else if(f12+b.w()>=screenWidth-2.0f-2.0f){f8+=screenWidth-2.0f-f12-b.w()+0.5f;freeX=false;}
        if(f13<=4.0f){f9+=2.0f-f13;freeY=false;}
        else if(f13+b.h()>=screenHeight-2.0f-2.0f){f9+=screenHeight-2.0f-f13-b.h();freeY=false;}
        b.offsetX=f8;b.offsetY=f9;
        if(pointer==null)return;
        double ax=(double)f8,ay=(double)f9;
        final float mx=(float)b.preX(),my=(float)b.preY();
        float cx=mx*b.scale+b.w()/2.0f,cy=my*b.scale+b.h()/2.0f,d;
        if(middleRow(pointer)&&Math.abs(d=screenHeight/2.0f-cy)<5.0f){ay+=(double)d;freeY=false;}
        if(middleColumn(pointer)&&Math.abs(d=screenWidth/2.0f-cx)<5.0f){ax+=(double)d;freeX=false;}
        final Box self=b;
        java.util.List<Box> near=new java.util.ArrayList<Box>(others);
        java.util.Collections.sort(near,new java.util.Comparator<Box>(){
            @Override public int compare(Box p,Box q){return Double.compare(apart(p,self,mx,my),apart(q,self,mx,my));}
        });
        for(Box o:near){
            if(!freeX&&!freeY)break;
            if(o==b||o.width<1.0f||o.height<1.0f)continue;
            float ox=(float)o.preX()*o.scale,oy=(float)o.preY()*o.scale,sx=mx*b.scale,sy=my*b.scale;
            float left=ox-sx,right=ox+o.w()-(sx+b.w()),after=ox+o.w()-sx,before=ox-(sx+b.w());
            float top=oy-sy,bottom=oy+o.h()-(sy+b.h()),under=oy+o.h()-sy,over=oy-(sy+b.h());
            if(freeX&&left>=-2.0f&&left<=2.0f){freeX=false;ax+=(double)left;}
            if(freeX&&right>=-2.0f&&right<=2.0f){freeX=false;ax+=(double)right;}
            if(freeX&&before>=-2.0f&&before<=2.0f){freeX=false;ax+=(double)before;}
            if(freeX&&after>=-2.0f&&after<=2.0f){freeX=false;ax+=(double)after;}
            if(freeY&&top>=-2.0f&&top<=2.0f){freeY=false;ay+=(double)top;}
            if(freeY&&bottom>=-2.0f&&bottom<=2.0f){freeY=false;ay+=(double)bottom;}
            if(freeY&&over>=-2.0f&&over<=2.0f){freeY=false;ay+=(double)over;}
            if(freeY&&under>=-2.0f&&under<=2.0f){freeY=false;ay+=(double)under;}
        }
        b.offsetX=(float)ax;b.offsetY=(float)ay;
    }
    private static boolean middleRow(Anchor a){return a==Anchor.CENTER_LEFT||a==Anchor.CENTER||a==Anchor.CENTER_RIGHT;}
    private static boolean middleColumn(Anchor a){
        return a==Anchor.TOP_CENTER||a==Anchor.CENTER||a==Anchor.BOTTOM_CENTER||a==Anchor.BOTTOM_CENTER_LEFT||a==Anchor.BOTTOM_CENTER_RIGHT;
    }

    /**
     * Returns how far another box is from the dragged one, which decides the order they are tried in.
     *
     * <p>This uses whole units and positions before scaling.
     */
    private static float apart(Box o,Box self,float mx,float my){
        int x=o==self?(int)mx:(int)(float)o.preX(),y=o==self?(int)my:(int)(float)o.preY();
        float dx=Math.max(Math.abs(x-(int)mx)-(int)self.w()/2,0),dy=Math.max(Math.abs(y-(int)my)-(int)self.h()/2,0);
        return dx*dx+dy*dy;
    }

    /**
     * Move the box by {@code dx} and {@code dy} units for an arrow key, keeping it 2 units inside the screen.
     *
     * @return False if it cannot move.
     */
    public static boolean nudge(Box b,float dx,float dy,float screenWidth,float screenHeight){
        float x=inside(b.offsetX+dx,b.offsetX,b.x(),b.w(),screenWidth),y=inside(b.offsetY+dy,b.offsetY,b.y(),b.h(),screenHeight);
        if(x==b.offsetX&&y==b.offsetY)return false;
        b.offsetX=x;b.offsetY=y;
        return true;
    }
    private static float inside(float wanted,float offset,float place,float size,float screen){
        float at=wanted-offset+place,last=screen-2.0f-size;
        if(last<2.0f)return wanted-at;
        if(at<2.0f)return wanted+2.0f-at;
        if(at>last)return wanted+last-at;
        return wanted;
    }

    /**
     * The corner handles in framebuffer coordinates, shared by drawing, hovering and pressing.
     *
     * <p>Corners run from left to right with the top row first.
     */
    public static final class Grips {
        public final int left, right, top, bottom, radius, reach;
        private final float cx, cy, dragX, dragY;

        public Grips(Box box, HudSpace space) {
            float[] b = box.drawnBounds(space);
            int d = space.density;
            radius = Math.max(4, Math.min(12, 3 * d));
            reach = radius + Math.max(3, radius * 2 / 3);
            cx = (b[0] + b[2] / 2) * d;
            cy = (b[1] + b[3] / 2) * d;
            dragX = Math.max(1, Math.min(radius, b[2] * d / 4));
            dragY = Math.max(1, Math.min(radius, b[3] * d / 4));
            left = edge(cx, b[2] * d, space.displayWidth, dragX);
            top = edge(cy, b[3] * d, space.displayHeight, dragY);
            right = space.displayWidth - edge(space.displayWidth - cx, b[2] * d, space.displayWidth, dragX);
            bottom = space.displayHeight - edge(space.displayHeight - cy, b[3] * d, space.displayHeight, dragY);
        }

        /**
         * Returns the position of a handle.
         *
         * <p>The corners of small boxes are spread to leave room to drag the center, even against the edge of the screen.
         */
        private int edge(float centre, float size, int limit, float drag) {
            int margin = radius + 1;
            int near = Math.max(margin, Math.round(centre - Math.max(size / 2, radius + drag + 1)));
            if (Math.abs(near - centre) <= drag) near = (int) Math.ceil(centre + drag + 1);
            int far = limit - margin;
            if (Math.abs(far - centre) <= drag) far = (int) Math.floor(centre - drag - 1);
            return Math.min(near, far - 2 * radius - 3);
        }

        public int x(int corner) { return (corner & 1) == 0 ? left : right; }
        public int y(int corner) { return corner < 2 ? top : bottom; }

        public int hit(float x, float y) {
            if (x < 0 || y < 0 || Math.abs(x - cx) <= dragX && Math.abs(y - cy) <= dragY) return -1;
            int corner = (x <= (left + right) / 2f ? 0 : 1) + (y <= (top + bottom) / 2f ? 0 : 2);
            return Math.abs(x - x(corner)) <= reach && Math.abs(y - y(corner)) <= reach ? corner : -1;
        }
    }

    /**
     * Resizes from the visible box at the time of the press, so that repeated mouse events never add up rounding
     * errors.
     */
    public static final class Resize {
        public final int corner;
        private final float pixelX, pixelY, scale, offsetX, offsetY, fixedX, fixedY, span, limit;
        private final boolean left, top;

        public Resize(Box box, HudSpace space, int corner, float x, float y, float ownScale) {
            this.corner = corner;
            left = (corner & 1) == 0;
            top = corner < 2;
            pixelX = x;
            pixelY = y;
            scale = ownScale;
            offsetX = box.offsetX;
            offsetY = box.offsetY;
            float[] b = box.drawnBounds(space);
            fixedX = b[0] + (left ? b[2] : 0);
            fixedY = b[1] + (top ? b[3] : 0);
            span = Math.max(24, (b[2] + b[3]) * space.density);
            float roomX = left ? fixedX : (float) space.width - fixedX;
            float roomY = top ? fixedY : (float) space.height - fixedY;
            float fit = ownScale * Math.min(roomX / b[2], roomY / b[3]);
            limit = Math.max(ownScale, (float) Math.floor(fit * 1000 + 0.001) / 1000);
        }

        public float scaleAt(float x, float y) {
            float delta = (left ? pixelX - x : x - pixelX) + (top ? pixelY - y : y - pixelY);
            if (delta == 0) return scale;
            return Math.min(limit, Math.round(scale * (1 + delta / span) * 1000) / 1000f);
        }

        public void place(Box box, float ownScale) {
            if (ownScale == scale) {
                box.offsetX = offsetX;
                box.offsetY = offsetY;
                return;
            }
            // solve for the offsets with the new scale and the original anchor, including the shifted row of the boss
            // bar
            box.offsetX = box.offsetY = 0;
            box.offsetX = fixedX - (left ? box.w() : 0) - box.x();
            box.offsetY = fixedY - (top ? box.h() : 0) - box.y();
        }
    }

    /**
     * Returns the scale that layouts older than version 6 were drawn at, where every pixel of the text and icons was a
     * whole number of screen pixels unless the box was shrunk below that.
     */
    public static float crisp(float scale, int density) {
        float pixels = scale * density;
        return pixels < 2 && scale < 1 ? scale : (float) Math.round(pixels) / density;
    }

    /**
     * Returns a scale as the HUD stores it, which is in thousandths.
     *
     * <p>A box as wide as the screen then grows by about a pixel at a time, and steps of 0.05 still add up exactly.
     */
    public static float scale(float value,float min,float max) {
        return Math.round(clamp(value,min,max)*1000)/1000f;
    }

    /**
     * Returns the tiles of the HUD cache a box touches, as the first column, first row, last column and last row.
     *
     * <p>The box and the margin around it are in units of {@code perUnit} device pixels.
     */
    public static int[] tiles(float[] box,float margin,float perUnit,int tile,int columns,int rows){
        return new int[]{
            Math.max(0,Math.min(columns-1,(int)Math.floor((box[0]-margin)*perUnit/tile))),Math.max(0,Math.min(rows-1,(int)Math.floor((box[1]-margin)*perUnit/tile))),
            Math.max(0,Math.min(columns-1,(int)Math.floor((box[0]+box[2]+margin)*perUnit/tile))),Math.max(0,Math.min(rows-1,(int)Math.floor((box[1]+box[3]+margin)*perUnit/tile)))};
    }
    private static float clamp(float value,float min,float max){return Math.max(min,Math.min(max,value));}
    private LayoutMath(){ }
}
