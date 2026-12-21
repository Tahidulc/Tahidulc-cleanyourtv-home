package com.gathin.broadcast;

import android.content.Context;
import android.graphics.*;
import android.text.format.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import static com.gathin.broadcast.PosterTheme.*;

/** Native display list in 1000 design units. Base art and UI are always separate. */
public final class MatchdayPosterCard {
    private static final int WHITE = Color.WHITE, INK = 0xff0d1526, CREAM = 0xfffff7e8;
    private static final Typeface BOLD = Typeface.create("sans-serif", Typeface.BOLD);
    private static volatile Typeface displayFont;
    private final Typeface tall;

    private static Typeface display(Context context) {
        if (displayFont == null) synchronized (MatchdayPosterCard.class) {
            if (displayFont == null) {
                try {
                    displayFont = Typeface.createFromAsset(context.getAssets(),
                            "broadcast/fonts/BarlowCondensed-800.ttf");
                } catch (RuntimeException missing) {
                    displayFont = Typeface.create("sans-serif-condensed", Typeface.BOLD);
                }
            }
        }
        return displayFont;
    }
    private static final Typeface ITALIC = Typeface.create("sans-serif", Typeface.ITALIC);
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF box = new RectF();
    private final Path path = new Path();
    private final ComingUp.Panel p;
    private final PosterTheme theme;
    private final float h;
    private final int a,b;
    private final Bitmap left,right,mark,badge;
    private static Bitmap lion, cup;

    // Owned by the app, shared across rail rebinds and video frames.
    private static synchronized Bitmap symbol(Context ctx, String slug, PosterTheme theme) {
        try {
            if ("eng.1".equals(slug) && (theme==SPLIT_GRUNGE_PROFILE ||
                    theme==MONOCHROME_FACEOFF || theme==STADIUM_RIVALRY)) {
                if (lion==null) lion=asset(ctx,"lion");
                return lion;
            }
            if ("uefa.champions".equals(slug) && theme==SPLIT_GRUNGE_PROFILE) {
                if (cup==null) cup=asset(ctx,"cup");
                return cup;
            }
        } catch (java.io.IOException ignored) {
            // A build without the supplemental art can still use the supplied competition logo.
        }
        return null;
    }

    private static Bitmap asset(Context ctx,String name) throws java.io.IOException {
        try (java.io.InputStream in=ctx.getAssets().open("broadcast/matchday/"+name+".png")) {
            return BitmapFactory.decodeStream(in);
        }
    }
    private final String home,away,versus,title,city,venue,round,when,date,shortDate,day,zone,label;
    private final boolean fight,race;
    private final MatchdayPlates.Plate art;
    private Bitmap base, overlay;
    private final int width,height;
    private final Paint frame = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);

    private static String clean(String s) { return s == null ? "" : s.trim(); }
    private static String upper(String s) { return clean(s).toUpperCase(Locale.getDefault()); }
    private static String first(String s,String fallback) { return clean(s).isEmpty() ? clean(fallback) : clean(s); }
    private static String format(String pattern, Date d) {
        return upper(new SimpleDateFormat(pattern,Locale.getDefault()).format(d));
    }
    private static Bitmap pic(ComingUpArt.Pics pics,String url,int w,int h) {
        return pics == null || clean(url).isEmpty() ? null : pics.get(url,w,h);
    }
    private static String surname(String name) { return name.substring(name.lastIndexOf(' ')+1); }

    private MatchdayPosterCard(Context ctx, ComingUp.Panel p, PosterTheme t, int width,
            MatchdayPlates.Plate plate, Bitmap left, Bitmap right, Bitmap mark, Bitmap badge) {
        this.p=p;
        tall=display(ctx);
        theme=t;
        this.width=width;
        h=1000*t.height();
        height=Math.round(width*t.height());
        art=plate == null ? new MatchdayPlates.Plate() : plate;
        this.left=left;
        this.right=right;
        Bitmap symbol=symbol(ctx,CompIcons.slugOf(p.compSlug,p.comp),t);
        this.mark=symbol!=null ? symbol : art.mark!=null ? art.mark : mark;
        this.badge=badge;
        a=art.home!=0 ? art.home : p.homeKit==0 ? 0xff55667c : p.homeKit|0xff000000;
        b=art.away!=0 ? art.away : p.awayKit==0 ? 0xff414557 : p.awayKit|0xff000000;
        label=PosterTheme.start(clean(p.sport),clean(p.comp));
        race=label.equals("LIGHTS OUT");
        fight=label.equals("RINGWALKS") || label.equals("MAIN CARD");
        boolean drivers=race && t==SPLIT_GRUNGE_PROFILE;
        boolean full=t==STADIUM_RIVALRY;
        String l=race ? first(art.left,p.constructorA) : full ? first(p.fullHome,first(art.left,p.home)) : first(art.left,p.home);
        String r=race ? first(art.right,p.constructorB) : full ? first(p.fullAway,first(art.right,p.away)) : first(art.right,p.away);
        home=upper(drivers ? first(p.familyA,surname(clean(p.homeWho))) : fight ? surname(clean(l)) : l);
        away=upper(drivers ? first(p.familyB,surname(clean(p.awayWho))) : fight ? surname(clean(r)) : r);
        versus=home.isEmpty() || away.isEmpty() ? upper(first(p.event,home)) : home+" v "+away;
        title=upper(first(art.title,race ? first(p.event,p.comp) : p.comp));
        city=upper(first(p.city,art.city));
        venue=upper(first(p.venue,art.venue));
        round=upper(first(art.round,race ? p.event : ""));
        Date start=new Date(p.start);
        when=p.start<=0 ? "" : DateFormat.getTimeFormat(ctx).format(start).toUpperCase(Locale.getDefault());
        date=p.start<=0 ? "" : format("MMMM dd",start);
        shortDate=p.start<=0 ? "" : format("MMM dd",start);
        day=p.start<=0 ? "" : format("EEEE",start);
        zone=p.start<=0 ? "" : format("z",start);
    }

    public static String state(ComingUp.Panel p,String look) {
        PosterTheme t=MatchdayPlates.theme(look,p);
        if(t==null) return "";
        return look+"|"+p.key+"|"+p.start+"|"+p.live+"|"+p.over+"|"+p.half+"|"+p.channel+"|"+p.city+"|"+p.status+"|"+p.scoreA+"|"+p.scoreB+"|"+p.channelLogo+"|"
                +p.homeKit+"|"+p.awayKit+"|"+p.venue+"|"+p.home+"|"+p.away+"|"+p.homeWho+"|"+p.awayWho+"|"
                +p.constructorA+"|"+p.constructorB+"|"+p.familyA+"|"+p.familyB+"|"+p.fullHome+"|"+p.fullAway+"|"+p.event+"|"+p.comp+"|"+p.compLogo+"|"+p.homeCrest+"|"+p.awayCrest+"|"+t+"|"
                +System.identityHashCode(MatchdayPlates.peek(p,t));
    }

    static String phase(ComingUp.Panel p) {
        return p.over ? "ft" : p.half || "HT".equalsIgnoreCase(p.status) ? "ht" : p.live ? "live" : "pre";
    }

    // Cache just the focused card's UI during the reveal. Logo bitmaps belong to the image loader.
    static Bitmap railOverlay(Context c,ComingUp.Panel p,PosterTheme t,MatchdayPlates.Plate plate,
                              int width,ComingUpArt.Pics pics) {
        MatchdayPosterCard card=new MatchdayPosterCard(c,p,t,width,plate,
                pic(pics,p.homeCrest,256,256),pic(pics,p.awayCrest,256,256),
                pic(pics,p.compLogo,240,240),pic(pics,p.channelLogo,360,120));
        card.moment(phase(p),p.scoreA,p.scoreB);
        return card.overlay;
    }

    public static Bitmap card(Context c, ComingUp.Panel p, String look, float k, float pad,
                              boolean focused, ComingUpArt.Pics pics) {
        PosterTheme t=MatchdayPlates.theme(look,p);
        int w=Math.max(4,Math.round(ComingUpArt.W*k));
        MatchdayPosterCard card=new MatchdayPosterCard(c,p,t,w,MatchdayPlates.peek(p,t),
                pic(pics,p.homeCrest,256,256),pic(pics,p.awayCrest,256,256),
                pic(pics,p.compLogo,240,240),pic(pics,p.channelLogo,360,120));
        int edge=Math.round(pad);
        Bitmap out=Bitmap.createBitmap(w+edge*2,card.height+edge*2,Bitmap.Config.ARGB_8888);
        Canvas cv=new Canvas(out);
        cv.translate(edge,edge);
        cv.scale(w/1000f,w/1000f);
        card.background(cv,null,k,pad);
        card.labels(cv,phase(p),p.scoreA,p.scoreB);
        if(focused) {
            Paint pen=card.pen;
            pen.reset();
            pen.setColor(WHITE);
            pen.setStyle(Paint.Style.STROKE);
            pen.setStrokeWidth(10);
            cv.drawRect(4,4,996,card.h-4,pen);
        }
        return out;
    }

    /** Called on FixturePosters' worker. Flatten borrowed cutouts before their owner can release them. */
    static MatchdayPosterCard movie(Context ctx, FixturePoster.Model model, int w,int h) {
        ComingUp.Panel data=model.panel;
        PosterTheme t=MatchdayPlates.theme(model.look,data);
        int width=Math.max(4,Math.round(Math.min(1440f,Math.min(w,h/t.height()))));
        MatchdayPosterCard m=new MatchdayPosterCard(ctx,data,t,width,MatchdayPlates.read(ctx,data,t),
                copy(model.home.crest),copy(model.away.crest),copy(model.compLogo),copy(model.channel));
        m.base=m.layer();
        m.overlay=m.layer();
        m.background(m.canvas(m.base),model,0,0);
        return m;
    }

    private static Bitmap copy(Bitmap b) { return b==null ? null : b.copy(Bitmap.Config.ARGB_8888,false); }
    private Bitmap layer() { return Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888); }
    private Canvas canvas(Bitmap bitmap) {
        Canvas cv=new Canvas(bitmap);
        cv.scale(width/1000f,width/1000f);
        return cv;
    }
    void moment(String state,int x,int y) {
        if(overlay==null) overlay=layer();
        overlay.eraseColor(0);
        labels(canvas(overlay),state,x,y);
    }
    long bytes() { return (long)width*height*8; }
    void recycle() {
        for(Bitmap image:new Bitmap[]{base,overlay,left,right,badge}) if(image!=null) image.recycle();
        if(mark!=null && mark!=art.mark && mark!=lion && mark!=cup) mark.recycle();
    }
    void draw(Canvas cv,long ms,int w,int hh) {
        float alpha=Math.max(0f,Math.min(1f,Math.min(ms/360f,(FixturePoster.DURATION_MS-ms)/550f)));
        cv.save();
        cv.translate((w-width)*.5f,(hh-height)*.5f);
        frame.setColor(WHITE);
        frame.setAlpha(Math.round(alpha*255));
        cv.drawBitmap(base,0,0,frame);
        // Only light and UI move. No per-frame allocation or photo transforms.
        float x=(ms/3500f*1.6f-.3f)*width;
        frame.setColor(0x0cfff4dc);
        frame.setAlpha(Math.round(12*alpha));
        cv.clipRect(0,0,width,height);
        for(int i=1;i<=5;i++) cv.drawCircle(x,height*.69f,width*.025f*i,frame);
        frame.setColor(WHITE);
        frame.setAlpha(Math.round(255*Math.max(0f,Math.min(alpha,(ms-140)/370f))));
        if(overlay!=null) cv.drawBitmap(overlay,0,0,frame);
        cv.restore();
    }

    private void fill(Canvas cv,int color,float x,float y,float r,float bot) {
        pen.setShader(null);
        pen.setColor(color);
        cv.drawRect(x,y,r,bot,pen);
    }
    private void grad(Canvas cv,float x,float y,float r,float bot,int... colors) {
        pen.setColor(WHITE);
        pen.setShader(new LinearGradient(0,y,0,bot,colors,null,Shader.TileMode.CLAMP));
        cv.drawRect(x,y,r,bot,pen);
        pen.setShader(null);
    }
    private void glow(Canvas cv,float x,float y,float radius,int color) {
        pen.setColor(WHITE);
        pen.setShader(new RadialGradient(x,y,radius,color,color&0xffffff,Shader.TileMode.CLAMP));
        cv.drawCircle(x,y,radius,pen);
        pen.setShader(null);
    }
    private void image(Canvas cv,Bitmap v,float x,float y,float w,float ht,int tint) {
        if(v==null || v.isRecycled()) return;
        float s=Math.min(w/v.getWidth(),ht/v.getHeight());
        float dx=v.getWidth()*s/2,dy=v.getHeight()*s/2;
        box.set(x-dx,y-dy,x+dx,y+dy);
        pen.setColor(WHITE);
        if(tint!=0) pen.setColorFilter(new PorterDuffColorFilter(tint,PorterDuff.Mode.SRC_IN));
        cv.drawBitmap(v,null,box,pen);
        pen.setColorFilter(null);
    }
    private void portrait(Canvas cv,Bitmap v,float x,float y,float w,float ht,int color) {
        if(v==null || v.isRecycled()) return;
        float scale=Math.max(w/v.getWidth(),ht/v.getHeight());
        float half=v.getWidth()*scale/2;
        box.set(x+w/2-half,y,x+w/2+half,y+v.getHeight()*scale);
        cv.save();
        cv.clipRect(x,y,x+w,y+ht);
        pen.setColor(WHITE);
        ColorMatrix cm=new ColorMatrix();
        boolean mono=theme==MONOCHROME_FACEOFF, duo=theme==SPLIT_GRUNGE_PROFILE;
        cm.setSaturation(mono || duo ? 0 : .82f);
        float red=duo ? .32f+Color.red(color)/225f : 1.18f;
        float green=duo ? .32f+Color.green(color)/225f : 1.06f;
        float blue=duo ? .32f+Color.blue(color)/225f : .92f;
        cm.postConcat(new ColorMatrix(new float[]{red,0,0,0,-16, 0,green,0,0,-19, 0,0,blue,0,-20, 0,0,0,1,0}));
        pen.setColorFilter(new ColorMatrixColorFilter(cm));
        cv.drawBitmap(v,null,box,pen);
        pen.setColorFilter(null);
        cv.restore();
    }

    private void diagonal(Canvas cv,FixturePoster.Model m,float k,float pad) {
        // The dividing line runs from (0, .69) to (1, .31). Side B leads from the right.
        grad(cv,0,0,1000,h,0xffefeeeb,0xffd4d4d4,0xfff6f5f3);
        for(int side=0;side<2;side++) {
            int color=side==0?a:b;
            float sign=side==0?1:-1;
            FixturePoster.Side team=m==null?null:side==0?m.home:m.away;
            Bitmap lead=team==null?null:team.players[0].photo;
            if(team==null) {
                ComingUpPhotos.Found photo=ComingUpPhotos.found(p,side==1);
                if(ComingUpPhotos.usable(ComingUpPhotos.sideKey(p,side==1),photo))
                    lead=ComingUpPhotos.half(photo,side==1,k,pad);
            }
            cv.save();
            if(side==1) cv.rotate(180,500,h/2);
            path.reset();
            path.moveTo(0,0); path.lineTo(1000,0); path.lineTo(1000,h*.31f); path.lineTo(0,h*.69f); path.close();
            cv.clipPath(path);
            grad(cv,0,0,1000,h*.69f,0x00ffffff,(color&0xffffff)|0x77000000,color);
            pen.setColor(0xddffffff);
            pen.setStrokeWidth(6);
            for(int n=0;n<3;n++) cv.drawLine(215+238*n,0,620+238*n,860,pen);
            cv.restore();
            for(int slot=2;slot>=0;slot--) {
                Bitmap photo=slot==0?lead:team==null?null:slot==1?team.players[1].photo:team.third.photo;
                float centre=500+sign*(slot==0?-275:slot==1?-45:140);
                float w=slot==0?462:300;
                float y=side==0?(slot==0?.09f:slot==1?.123f:.046f):(slot==0?.23f:slot==1?.52f:.55f);
                float bottom=side==0?(slot==0?.79f:slot==1?.52f:.43f):.94f;
                portrait(cv,photo,centre-w/2,h*y,w,h*(bottom-y),color);
            }
        }
        pen.setStrokeWidth(6);
        pen.setColor(WHITE);
        cv.drawLine(0,h*.69f,1000,h*.31f,pen);
    }

    private void background(Canvas cv,FixturePoster.Model m,float k,float pad) {
        if(art.base!=null) {
            box.set(0,0,1000,h);
            cv.drawBitmap(art.base,null,box,pen);
            return;
        }
        if(theme==DIAGONAL_SIX_SLICE) {
            diagonal(cv,m,k,pad);
            return;
        }
        boolean derby=theme==STADIUM_RIVALRY;
        if(derby && m!=null && m.stadium!=null) portrait(cv,m.stadium,0,h*.38f,1000,h*.62f,a);
        boolean mono=theme==MONOCHROME_FACEOFF, sofa=theme==EDITORIAL_CHESTERFIELD;
        java.util.Random seed=new java.util.Random(51);
        for(int i=0;i<2;i++) {
            int color=i==0?a:b;
            int x=i*500;
            if(derby) {
                boolean ground=m!=null && m.stadium!=null;
                grad(cv,x,0,x+500,h,0xff090a0c,0xff0c0e13,ground?0x660b1017:0xff11141a,ground?0x6004050a:0xff06080c);
                glow(cv,x+250,h*.51f,560,(color&0xffffff)|0xad000000);
                for(int j=0;j<9;j++) glow(cv,x+seed.nextInt(500),h*(.29f+seed.nextFloat()*.2f),12+seed.nextInt(27),(color&0xffffff)|0x85000000);
            } else grad(cv,x,0,x+500,h,0xff080b11,mono ? 0xff513d30 : color,0xff0c1017);
            if(sofa) fill(cv,0xfff2f0ec,x,0,x+500,.62f*h);
            if(theme==BOKEH_TIERED_COLLAGE) for(int j=0;j<24;j++)
                glow(cv,x+seed.nextInt(500),seed.nextInt(880),24+seed.nextInt(115),0x55fff4df);
            if(theme==ARENA_SPOTLIGHT_DUEL) {
                fill(cv,0xbb030508,x,0,x+500,h);
                glow(cv,x+250,110,450,0x99fffbee);
                glow(cv,x+250,980,290,0x55fffbee);
            }
            Bitmap crest=i==0?left:right;
            if(!derby) image(cv,crest,x+250,h*(sofa?.775f:.44f),sofa?260:410,sofa?260:410,0x48ffffff);
            FixturePoster.Side side=m==null?null:i==0?m.home:m.away;
            Bitmap v=side!=null?side.players[0].photo:null;
            // Use the already eye-aligned local crop. The half cache schedules a cold
            // decode off the UI thread and notifies the rail when the photo is ready.
            if(m==null && !sofa) {
                ComingUpPhotos.Found f=ComingUpPhotos.found(p,i==1);
                if(ComingUpPhotos.usable(ComingUpPhotos.sideKey(p,i==1),f))
                    v=ComingUpPhotos.half(f,i==1,k,pad);
            }
            if(theme==SPLIT_PANEL_CHIAROSCURO) {
                for(int j=0;j<2;j++) {
                    float u=(i==0?0:600)+200*j;
                    for(int z=0;z<5;z++) {
                        pen.setColor(0x30000000);
                        pen.setStrokeWidth(36);
                        cv.drawLine(u,130+z*145,u+200,20+z*145,pen);
                    }
                    if(side!=null && side.players[1].photo!=null)
                        portrait(cv,j==0?v:side.players[1].photo,u,0,200,.7f*h,color);
                }
                // A single verified photo spans the pair instead of duplicating an athlete.
                if(side==null || side.players[1].photo==null)
                    portrait(cv,v,i==0?0:600,0,400,.7f*h,color);
            } else if(mono || theme==SPLIT_GRUNGE_PROFILE) {
                portrait(cv,v,x,0,500,h,color);
                if(mono && !fight && side!=null) {
                    portrait(cv,side.players[1].photo,i==0?260:540,h*.44f,200,h*.26f,color);
                }
            } else if(derby) {
                portrait(cv,v,x,h*.306f,500,h*.694f,color);
            } else if(!sofa) {
                portrait(cv,v,x,h*.12f,500,h*.64f,color);
            }
        }
        if(theme==SPLIT_PANEL_CHIAROSCURO && m!=null && m.stadium!=null)
            portrait(cv,m.stadium,0,h*.7f,1000,h*.3f,a);
        if(theme==NEON_ENERGY_BEAM) {
            pen.setColor(WHITE);
            pen.setStrokeWidth(8);
            cv.drawLine(500,0,500,h,pen);
            for(int n=0;n<8;n++) glow(cv,500,n*140,108,0x88ffffff);
        }
        if(theme==SPLIT_GRUNGE_PROFILE || mono || sofa) {
            for(int j=0;j<220;j++) {
                int x=seed.nextInt(1000),y=seed.nextInt((int)h);
                pen.setColor(j%2==0?0x22ffffff:0x22000000);
                cv.drawCircle(x,y,seed.nextInt(6)+1,pen);
            }
            float x=500;
            for(int y=0;y<h;y+=12) {
                float end=495+seed.nextInt(11);
                pen.setStrokeWidth(1+seed.nextInt(5));
                pen.setColor(0x77635b51);
                cv.drawLine(x,y,end,y+12,pen);
                x=end;
            }
        }
    }

    private void font(float size,Typeface font,float tracking,int color) {
        pen.setTypeface(font);
        pen.setTextSize(size);
        pen.setLetterSpacing(tracking);
        pen.setTextScaleX(font==tall ? .84f : 1f);
        pen.setTextAlign(Paint.Align.CENTER);
        pen.setColor(color);
    }
    private void text(Canvas cv,String s,float x,float y,float max,float size,int color,Typeface face,float tracking) {
        if(s.isEmpty()) return;
        font(size,face,tracking,color);
        float w=pen.measureText(s);
        if(w>max) pen.setTextScaleX(pen.getTextScaleX()*max/w);
        cv.drawText(s,x,y*h,pen);
    }
    private void line(Canvas cv,String s,float y,float max,float size,int color) {
        text(cv,s,500,y,max,size,color,BOLD,.02f);
    }
    static int contrastTint(Bitmap logo,int foreground) {
        if(!logo.hasAlpha() || logo.getConfig()==Bitmap.Config.HARDWARE) return 0;
        int transparent=0, faint=0, ink=0;
        // Sample a small grid once when composing the overlay, never per movie frame.
        for(int row=0;row<8;row++) for(int col=0;col<16;col++) {
            int pixel=logo.getPixel((2*col+1)*logo.getWidth()/32,(2*row+1)*logo.getHeight()/16);
            if(Color.alpha(pixel)<60) { transparent++; continue; }
            ink++;
            float light=Color.luminance(pixel);
            if(foreground==WHITE ? light<.13f : light>.78f) faint++;
        }
        return transparent>24 && ink>0 && faint*3>=ink ? foreground : 0;
    }

    private void channel(Canvas cv,String lead,float y,float size,int color,boolean finalScore,boolean square) {
        boolean show=!finalScore && (badge!=null || !clean(p.channel).isEmpty());
        if(!show) {
            if(!lead.equals("LIVE ON")) line(cv,lead,y,900,size,color);
            return;
        }
        font(size,BOLD,.01f,color);
        float th=size*(badge==null?.94f:theme==SPLIT_GRUNGE_PROFILE?1f:1.1f);
        float w=badge==null ? Math.min(340,pen.measureText(upper(p.channel))+24)
                : Math.min(380,th*badge.getWidth()/badge.getHeight());
        float gap=lead.isEmpty()?0:square?size*1.1f:size*.55f;
        float tw=Math.min(500,pen.measureText(lead)), x=(1000-tw-gap-w)/2;
        text(cv,lead,x+tw/2,y,tw,size,color,BOLD,.01f);
        float mid=y*h-size*.36f;
        x+=tw;
        if(square && gap>0) fill(cv,color,x+gap*.4f,mid-size*.1f,x+gap*.6f,mid+size*.1f);
        x+=gap;
        if(badge!=null) {
            // Transparent wordmarks need contrast on dark shirts or light plaster.
            image(cv,badge,x+w/2,mid,w,th,contrastTint(badge,color));
        }
        else {
            pen.setColor(color);
            pen.setStrokeWidth(2);
            pen.setStyle(Paint.Style.STROKE);
            cv.drawRect(x,mid-th*.62f,x+w,mid+th*.62f,pen);
            pen.setStyle(Paint.Style.FILL);
            text(cv,upper(p.channel),x+w/2,y-.002f,w-12,size*.84f,color,BOLD,0);
        }
    }

    // The reference is 883 x 1152. Draw in those coordinates before scaling to the card.
    private void rivalry(Canvas cv, boolean pre, boolean ft, String score, String result, String phase) {
        cv.save();
        cv.scale(1000f/883f,1000f/883f);
        String league=clean(p.comp);
        int space=league.indexOf(' ');
        if(mark!=null && space>0) {
            String one=league.substring(0,space), two=league.substring(space+1);
            font(29,BOLD,-.035f,WHITE);
            float lw=pen.measureText(one), rw=pen.measureText(two);
            float mid=438.5f+(Math.min(325,lw)-Math.min(325,rw))/2;
            text(cv,one,mid-25-Math.min(325,lw)/2,121f/h,325,29,WHITE,BOLD,-.035f);
            image(cv,mark,mid,111,40,46,WHITE);
            text(cv,two,mid+25+Math.min(325,rw)/2,121f/h,325,29,WHITE,BOLD,-.035f);
        } else {
            if(mark!=null) image(cv,mark,441.5f,110,180,46,WHITE);
            else text(cv,league,441.5f,121f/h,730,29,WHITE,BOLD,-.035f);
        }
        if(home.isEmpty() || away.isEmpty()) {
            text(cv,versus,441.5f,220f/h,800,34,WHITE,BOLD,0);
        } else {
            font(34,BOLD,0,WHITE);
            float lw=pen.measureText(home), rw=pen.measureText(away);
            float scale=Math.min(1f,664f/(lw+rw));
            lw*=scale;
            rw*=scale;
            float mid=438.5f+(lw-rw)/2;
            float gap=104;
            int ca=bright(a), cb=bright(b);
            pen.setShadowLayer(9,0,0,a);
            text(cv,home,mid-gap/2-lw/2,220f/h,lw,34,ca,BOLD,0);
            pen.setShadowLayer(9,0,0,b);
            text(cv,away,mid+gap/2+rw/2,220f/h,rw,34,cb,BOLD,0);
            pen.setShadowLayer(13,0,0,0x80ffffff);
            text(cv,pre?"V":score,mid,224f/h,gap-8,pre?45:32,WHITE,ITALIC,0);
        }
        pen.clearShadowLayer();
        if(pre) {
            font(19,Typeface.DEFAULT,0,WHITE);
            float dayW=pen.measureText(day+", ");
            font(19,BOLD,0,WHITE);
            float dateW=pen.measureText(date);
            float shrink=Math.min(1,334/Math.max(1f,dayW+dateW));
            dayW*=shrink;
            dateW*=shrink;
            cv.save();
            cv.scale(1.06f,1,322,296);
            text(cv,day+", ",322-dateW/2,296f/h,dayW,19,WHITE,Typeface.DEFAULT,0);
            text(cv,date,322+dayW/2,296f/h,dateW,19,WHITE,BOLD,0);
            cv.restore();
            text(cv,when+" "+label,602,296f/h,188,19,WHITE,Typeface.DEFAULT,0);
        } else {
            cv.save();
            cv.scale(.883f,.883f);
            // The score replaces the V for two-sided fixtures. An event-only heading has no score slot.
            String detail = home.isEmpty() || away.isEmpty() ? result : phase;
            channel(cv,detail,296f/1152,22,WHITE,ft,true);
            cv.restore();
        }
        pen.setShadowLayer(6,0,2,0xaa000000);
        image(cv,left,447,438,106,106,WHITE);
        image(cv,mark,447,542,48,55,WHITE);
        image(cv,right,447,649,106,106,WHITE);
        pen.clearShadowLayer();
        cv.restore();
    }

    private static int bright(int rgb) {
        float mix=Color.luminance(rgb)<.12f?.42f:.25f;
        return Color.rgb(Math.round(Color.red(rgb)*(1-mix)+255*mix),
                Math.round(Color.green(rgb)*(1-mix)+255*mix),
                Math.round(Color.blue(rgb)*(1-mix)+255*mix));
    }

    private void twoTone(Canvas cv,String value,String split,float y,float size) {
        int pos=split.isEmpty()?-1:value.lastIndexOf(split);
        if(pos<1) {
            text(cv,value,500,y,902,size,INK,tall,0);
            return;
        }
        boolean raceTitle=split.equals(" GRAND PRIX");
        String first=value.substring(0,pos);
        String accent=raceTitle?split:" V ";
        String last=raceTitle?"":value.substring(pos+split.length());
        font(size,tall,0,INK);
        float l=pen.measureText(first), r=pen.measureText(last);
        float middleSize=raceTitle?size:size*.67f;
        font(middleSize,tall,0,INK);
        float m=pen.measureText(accent), total=l+m+r;
        cv.save();
        cv.scale(Math.min(1,902/total),1,500,0);
        float start=500-total/2;
        text(cv,first,start+l/2,y,l,size,INK,tall,0);
        text(cv,accent,start+l+m/2,raceTitle?y:y-.013f,m,middleSize,0xffbe152f,tall,0);
        text(cv,last,start+l+m+r/2,y,r,size,INK,tall,0);
        cv.restore();
    }

    private void labels(Canvas cv,String moment,int x,int y) {
        boolean pre="pre".equals(moment), ft="ft".equals(moment), ht="ht".equals(moment);
        String state=ft?"FULL TIME":ht?"HALF TIME":pre?"":"LIVE";
        String score=x<0 || y<0 ? "" : x+" - "+y;
        String result=pre ? when : (score.isEmpty()?"":score+"  •  ")+(ft?"FT":ht?"HT":first(p.status,"LIVE"));
        String schedule=pre ? day+", "+date+"   •   "+when+" "+label : state;
        if(ft && x>=0 && y>=0 && x!=y) glow(cv,x>y?150:850,h*.52f,400,0x42ffcc6a);
        if(theme!=EDITORIAL_CHESTERFIELD && theme!=STADIUM_RIVALRY && theme!=DIAGONAL_SIX_SLICE) grad(cv,0,h*.78f,1000,h,0x00000000,0xb0000000);
        pen.setShadowLayer(6,0,2,0x66000000);
        switch(theme) {
            case DIAGONAL_SIX_SLICE:
                pen.clearShadowLayer();
                glow(cv,230,h*.966f,390,0xeff6f4f0);
                grad(cv,0,h*.887f,495,h,0x00f2f0ed,0xe0f2f0ed,0xfff2f0ed);
                image(cv,left,110,h*.091f,88,114,0);
                image(cv,mark,913,h*.065f,86,86,0);
                image(cv,right,879,h*.92f,99,103,0);
                String pair=home.isEmpty() || away.isEmpty()?versus:home+" — "+away;
                text(cv,pair,251,.943f,380,22,INK,BOLD,.055f);
                fill(cv,INK,61,h*.947f,441,h*.947f+1.4f);
                String timing=pre?(day+", "+date+(when.isEmpty()?"":"  •  "+when+" "+zone)):result;
                text(cv,timing,251,.96f,370,14,INK,BOLD,.04f);
                String feed=ft?"":upper(p.channel);
                if(badge!=null && !ft && feed.isEmpty()) {
                    text(cv,venue,207,.971f,260,12,INK,BOLD,.055f);
                    image(cv,badge,389,h*.968f,81,15,contrastTint(badge,INK));
                } else {
                    text(cv,venue+(venue.isEmpty() || feed.isEmpty()?"":"  •  ")+feed,
                            251,.971f,370,12,INK,BOLD,.055f);
                }
                break;
            case STADIUM_RIVALRY:
                rivalry(cv,pre,ft,score,result,ht || ft ? state : first(p.status,state));
                break;
            case SPLIT_PANEL_CHIAROSCURO:
                pen.clearShadowLayer();
                grad(cv,400,0,600,h*.72f,INK,0xff16173a,0xff242646,0xffedf1ff);
                fill(cv,0x77ffffff,499,0,501,h*.122f);
                fill(cv,0x77ffffff,499,h*.45f,501,h*.595f);
                if(fight || left==null) text(cv,home,500,.23f,176,49,WHITE,tall,0);
                else image(cv,left,500,h*.207f,112,110,WHITE);
                if(fight || right==null) text(cv,away,500,.38f,176,49,WHITE,tall,0);
                else image(cv,right,500,h*.37f,112,110,WHITE);
                line(cv,pre?"VS":score.isEmpty()?state:score,.296f,184,29,fight?0xffd82237:WHITE);
                grad(cv,0,h*.595f,1000,h*.759f,0x00ffffff,0xaff0f4ff,0xf8ffffff,0x00ffffff);
                image(cv,mark,500,h*.65f,100,46,0);
                line(cv,schedule,.699f,930,22,INK);
                channel(cv,"LIVE ON",.724f,17,INK,ft,false);
                font(16,BOLD,0,WHITE);
                float venueWidth=Math.min(405,pen.measureText(venue));
                text(cv,venue,76+venueWidth/2,.956f,405,16,WHITE,BOLD,0);
                font(16,BOLD,0,WHITE);
                float matchWidth=Math.min(405,pen.measureText(upper(versus)));
                text(cv,upper(versus),924-matchWidth/2,.956f,405,16,WHITE,BOLD,0);
                break;
            case SPLIT_GRUNGE_PROFILE:
                // The belt and series marks have a much shallower silhouette than a trophy.
                image(cv,mark,500,h*(race?.451f:fight?.445f:.427f),
                        race?203:fight?290:185,race?59:fight?118:157,0);
                if(race) {
                    int split=title.lastIndexOf(" GRAND PRIX");
                    line(cv,split<0?title:title.substring(0,split),.5f,516,39,WHITE);
                    if(split>=0) line(cv,title.substring(split+1),.53f,516,39,WHITE);
                } else if(!title.isEmpty()) {
                    font(28,BOLD,.02f,INK);
                    float half=Math.min(302,Math.max(137,pen.measureText(title)/2+18));
                    path.reset();
                    path.moveTo(508-half,h*.497f);
                    path.lineTo(508+half,h*.497f);
                    path.lineTo(492+half,h*.527f);
                    path.lineTo(492-half,h*.527f);
                    path.close();
                    pen.setColor(WHITE);
                    cv.drawPath(path,pen);
                    pen.clearShadowLayer();
                    line(cv,title,.52f,2*half-22,28,INK);
                }
                text(cv,city,500,.549f,575,22,WHITE,BOLD,.155f);
                text(cv,pre?date:state,500,.916f,870,87,WHITE,tall,-.018f);
                text(cv,versus,500,.942f,914,27,WHITE,BOLD,.175f);
                channel(cv,result,.965f,24,WHITE,ft,true);
                break;
            case MONOCHROME_FACEOFF:
                pen.clearShadowLayer();
                grad(cv,451,0,549,h*.688f,0x00000000,0x3519110d,0xad997d65,0xffffe9c2);
                text(cv,ht?"HALF":shortDate,500,.227f,97,39,CREAM,tall,0);
                text(cv,ht?"TIME":ft?"FULL TIME":day,500,.249f,98,33,CREAM,tall,0);
                if(!ft && (!clean(p.channel).isEmpty() || badge!=null)) {
                    text(cv,"LIVE ON",500,.271f,98,34,CREAM,tall,0);
                    if(!clean(p.channel).isEmpty()) text(cv,upper(p.channel),500,.287f,98,21,CREAM,tall,0);
                    else image(cv,badge,500,.282f*h,97,24,CREAM);
                }
                glow(cv,500,h*.774f,358,0xad9e5015);
                text(cv,upper(p.comp)+(round.isEmpty()?"":" • "+round),500,.71f,810,24,CREAM,tall,.09f);
                pen.setShadowLayer(20,0,0,0xffffa34a);
                text(cv,home.isEmpty()?versus:home,500,.78f,830,136,CREAM,tall,-.024f);
                if(!away.isEmpty()) {
                    font(136,tall,-.024f,CREAM);
                    float span=Math.min(760,pen.measureText(away));
                    text(cv,"VS",467-span/2,.82f,50,41,CREAM,tall,0);
                    text(cv,away,500,.855f,760,136,CREAM,tall,-.024f);
                }
                pen.clearShadowLayer();
                image(cv,mark,500,h*.905f,160,79,CREAM);
                text(cv,pre?when+" "+zone:result,500,.949f,310,25,CREAM,tall,0);
                font(23,tall,0,CREAM);
                String anchor=venue+(city.isEmpty()?"":venue.isEmpty()?city:" / "+city);
                float span=Math.min(307,pen.measureText(anchor));
                text(cv,anchor,26+span/2,.949f,307,23,CREAM,tall,0);
                String partners=upper(art.sponsors);
                font(23,tall,0,CREAM);
                float partnerWidth=Math.min(307,pen.measureText(partners));
                text(cv,partners,974-partnerWidth/2,.949f,307,23,CREAM,tall,0);
                break;
            case EDITORIAL_CHESTERFIELD:
                pen.clearShadowLayer();
                // Keep the full editorial header above the seated subjects at 49%.
                boolean football="football".equals(p.sport) || "soccer".equals(p.sport);
                grad(cv,0,0,1000,h*.46f,0x98f2f0ec,0xaaf2f0ec,0x91f2f0ec,0x00f2f0ec);
                String competition=upper(p.comp);
                font(41,BOLD,.005f,INK);
                float titleWidth=Math.min(745,pen.measureText(competition));
                float iconHeight=football?55:46;
                float iconWidth=mark==null?0:Math.min(130,iconHeight*mark.getWidth()/mark.getHeight());
                float gap=iconWidth>0 && titleWidth>0?17:0;
                image(cv,mark,500-(titleWidth+gap)/2,h*(football?.112f:.105f),iconWidth,iconHeight,football?INK:0);
                text(cv,competition,500+(iconWidth+gap)/2,football?.124f:.118f,745,41,INK,BOLD,.005f);
                if(!pre) {
                    line(cv,versus,.207f,860,48,INK);
                    line(cv,result,.294f,860,76,INK);
                } else if(race || away.isEmpty()) {
                    twoTone(cv,title,race?" GRAND PRIX":"",.31f,142);
                } else if(fight || left==null || right==null) {
                    twoTone(cv,versus," v ",.27f,144);
                } else {
                    image(cv,left,283,h*.236f,282,236,0);
                    image(cv,right,717,h*.236f,282,236,0);
                    text(cv,"V",500,.266f,90,86,0xffbe152f,BOLD,0);
                }
                text(cv,schedule,500,.369f,915,35,INK,Typeface.DEFAULT,0);
                text(cv,venue,500,.401f,888,football?36:33,0xff9e1932,ITALIC,.01f);
                channel(cv,"LIVE ON",.433f,football?28:25,INK,ft,false);
                break;
            default:
                boolean top=theme==ARENA_SPOTLIGHT_DUEL || theme==NEON_ENERGY_BEAM;
                grad(cv,0,h*.59f,1000,h,0x00000000,0xd4080c15);
                image(cv,mark,500,h*(top?.066f:.646f),140,92,0);
                line(cv,title,top?.14f:.708f,825,29,WHITE);
                if(top) {
                    image(cv,left,139,h*.11f,104,104,0);
                    image(cv,right,861,h*.11f,104,104,0);
                }
                text(cv,upper(versus),500,.793f,912,88,WHITE,tall,-.016f);
                line(cv,pre?shortDate+"  •  "+when+" "+label:result,.845f,895,32,WHITE);
                text(cv,venue,500,.884f,840,25,WHITE,BOLD,.1f);
                channel(cv,"LIVE ON",.943f,29,WHITE,ft,false);
        }
        pen.clearShadowLayer();
    }
}
