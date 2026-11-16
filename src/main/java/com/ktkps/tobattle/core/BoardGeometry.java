package com.ktkps.tobattle.core;

/** Authoritative table geometry in logical card units, never screen coordinates. */
public final class BoardGeometry {
    public static final double WIDTH=20,HEIGHT=30;
    // Three card heights plus four gaps of 8% of a card height, including the outer margins.
    public static final double HALF_WIDTH=86,HALF_HEIGHT=49.8;
    private static final double HERO_MARGIN=1;
    private static final double EPS=1e-9;
    private BoardGeometry(){}
    public record Pose(double x,double y,double angle){
        public Pose{
            if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(angle)||Math.abs(x)>512||Math.abs(y)>512)throw new IllegalArgumentException("Invalid board pose");
            angle=(angle%360+360)%360;
        }
    }
    public record Intersection(double distance,double exit,CardSide side,CardSide exitSide){}
    /** Keep the whole rotated card on the shared table, not just its centre. */
    public static Pose bound(Pose pose){return bound(pose,HALF_WIDTH,HALF_HEIGHT);}
    public static Pose bound(Pose pose,double halfWidth,double halfHeight){
        double angle=Math.toRadians(pose.angle()),c=Math.abs(Math.cos(angle)),s=Math.abs(Math.sin(angle));
        double hx=(WIDTH*c+HEIGHT*s)/2,hy=(WIDTH*s+HEIGHT*c)/2;
        return new Pose(Math.clamp(pose.x(),-halfWidth+hx,halfWidth-hx),
                Math.clamp(pose.y(),-halfHeight+hy,halfHeight-hy),pose.angle());
    }
    public static boolean inside(Pose pose){var bounded=bound(pose);return Math.abs(pose.x()-bounded.x())<=EPS&&Math.abs(pose.y()-bounded.y())<=EPS;}
    public static Pose startingHero(boolean opposite){
        return new Pose(-HALF_WIDTH+WIDTH/2+HERO_MARGIN,
                (opposite?-1:1)*HEIGHT*.8,opposite?180:0);
    }
    public static double distanceSquared(Pose a,Pose b){return (a.x-b.x)*(a.x-b.x)+(a.y-b.y)*(a.y-b.y);}

    public record Offset(double x,double y) {
        public double length(){return Math.hypot(x,y);}
    }
    /** SAT translations that separate the first rotated rectangle from the second. */
    public static java.util.List<Offset> separations(Pose source,Pose target){
        var result=new java.util.ArrayList<Offset>();
        double sa=Math.toRadians(source.angle()),ta=Math.toRadians(target.angle());
        double[] angles={sa,sa+Math.PI/2,ta,ta+Math.PI/2};
        for(double a:angles){
            double nx=Math.cos(a),ny=Math.sin(a);
            double radius=WIDTH/2*(Math.abs(Math.cos(a-sa))+Math.abs(Math.cos(a-ta)))
                    +HEIGHT/2*(Math.abs(Math.sin(a-sa))+Math.abs(Math.sin(a-ta)));
            double delta=(source.x()-target.x())*nx+(source.y()-target.y())*ny;
            if(Math.abs(delta)>=radius-EPS)return java.util.List.of();
            double positive=radius-delta+.025,negative=-radius-delta-.025;
            result.add(new Offset(nx*positive,ny*positive));result.add(new Offset(nx*negative,ny*negative));
        }
        result.sort(java.util.Comparator.comparingDouble(Offset::length));
        return java.util.List.copyOf(result);
    }
    public static double halfLength(CardSide side){return side==CardSide.FRONT||side==CardSide.BACK?HEIGHT/2:WIDTH/2;}
    public static Offset edge(Pose pose,CardSide side){
        double a=Math.toRadians(pose.angle()),length=halfLength(side);
        return new Offset(pose.x()+length*(side.x*Math.cos(a)-side.y*Math.sin(a)),
                pose.y()+length*(side.x*Math.sin(a)+side.y*Math.cos(a)));
    }
    /** All four rays start at the source centre, including while cards overlap. */
    public static Intersection intersect(Pose source,CardSide side,Pose target){return ray(source,side,target);}
    public static CardSide opposite(CardSide side){return CardSide.values()[(side.ordinal()+2)%4];}
    /** Corner ties prefer x; equal-distance object ties are resolved by targeting. */
    private static Intersection ray(Pose source,CardSide side,Pose target){
        double sa=Math.toRadians(source.angle),ta=Math.toRadians(target.angle),c=Math.cos(ta),s=Math.sin(ta);
        double dx=side.x*Math.cos(sa)-side.y*Math.sin(sa),dy=side.x*Math.sin(sa)+side.y*Math.cos(sa);
        double ox=source.x-target.x,oy=source.y-target.y;
        double[] origin={ox*c+oy*s,-ox*s+oy*c},direction={dx*c+dy*s,-dx*s+dy*c},half={WIDTH/2,HEIGHT/2};
        double near=Double.NEGATIVE_INFINITY,far=Double.POSITIVE_INFINITY;CardSide entering=null,leaving=null;
        for(int axis=0;axis<2;axis++){
            if(Math.abs(direction[axis])<EPS){if(Math.abs(origin[axis])>half[axis]+EPS)return null;continue;}
            double a=(-half[axis]-origin[axis])/direction[axis],b=(half[axis]-origin[axis])/direction[axis];
            double first=Math.min(a,b);
            if(first>near+EPS){near=first;entering=axis==0?(direction[axis]>0?CardSide.LEFT:CardSide.RIGHT):(direction[axis]>0?CardSide.FRONT:CardSide.BACK);}
            double last=Math.max(a,b);if(last<far-EPS){far=last;leaving=axis==0?(direction[axis]>0?CardSide.RIGHT:CardSide.LEFT):(direction[axis]>0?CardSide.BACK:CardSide.FRONT);}
            if(near>far+EPS)return null;
        }
        if(far<EPS||entering==null)return null;
        return new Intersection(Math.max(0,near),far,near< -EPS?leaving:entering,leaving);
    }
    public static CardSide incoming(Pose source,Pose target){
        double a=Math.toRadians(target.angle),dx=source.x-target.x,dy=source.y-target.y;
        double x=dx*Math.cos(a)+dy*Math.sin(a),y=-dx*Math.sin(a)+dy*Math.cos(a);
        return Math.abs(x)/(WIDTH/2)>=Math.abs(y)/(HEIGHT/2)?(x>=0?CardSide.RIGHT:CardSide.LEFT):(y>=0?CardSide.BACK:CardSide.FRONT);
    }
    public static boolean inRay(Pose source, Pose target) {
        double sourceAngle = Math.toRadians(source.angle);
        double dx = Math.sin(sourceAngle), dy = -Math.cos(sourceAngle);
        double ox = source.x + dx * HEIGHT / 2 - target.x;
        double oy = source.y + dy * HEIGHT / 2 - target.y;
        double targetAngle = Math.toRadians(target.angle), c = Math.cos(targetAngle), s = Math.sin(targetAngle);
        double[] origin = {ox * c + oy * s, -ox * s + oy * c};
        double[] direction = {dx * c + dy * s, -dx * s + dy * c};
        double[] half = {WIDTH / 2, HEIGHT / 2};
        double near = 0, far = Double.POSITIVE_INFINITY;
        for (int axis = 0; axis < 2; axis++) {
            if (Math.abs(direction[axis]) < 1e-10) {
                if (Math.abs(origin[axis]) > half[axis]) return false;
            } else {
                double a = (-half[axis] - origin[axis]) / direction[axis];
                double b = (half[axis] - origin[axis]) / direction[axis];
                near = Math.max(near, Math.min(a, b)); far = Math.min(far, Math.max(a, b));
                if (near > far) return false;
            }
        }
        return true;
    }
}
