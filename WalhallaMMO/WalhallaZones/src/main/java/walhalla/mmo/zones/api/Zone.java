package walhalla.mmo.zones.api;

import org.bukkit.Location;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Zone definition supporting legacy cuboids, radial rings, polygonal perimeters and global fallback.
 */
public class Zone {

    public enum Shape {
        GLOBAL,
        CUBOID,
        RADIAL,
        POLYGON
    }

    public static final class PolygonPoint {
        private final int x;
        private final int z;

        public PolygonPoint(int x, int z) {
            this.x = x;
            this.z = z;
        }

        public int getX() { return x; }
        public int getZ() { return z; }
    }

    private final String id;
    private final String name;
    private final ZoneType type;
    private final String world;
    private final Shape shape;
    private final int priority;
    private final String cityName;

    // Cuboid
    private final int minX, minY, minZ;
    private final int maxX, maxY, maxZ;

    // Radial
    private final int centerX, centerZ;
    private final int innerRadius;
    private final int outerRadius;

    // Polygon
    private final List<PolygonPoint> polygonPoints;

    /** Legacy bounded cuboid zone. */
    public Zone(String id, String name, ZoneType type,
                String world, int minX, int minY, int minZ,
                int maxX, int maxY, int maxZ) {
        this(id, name, type, world, Shape.CUBOID, 0, null,
                minX, minY, minZ, maxX, maxY, maxZ,
                0, 0, 0, 0, List.of());
    }

    /** Legacy global zone. */
    public Zone(String id, String name, ZoneType type) {
        this(id, name, type, null, Shape.GLOBAL, 0, null,
                0, 0, 0, 0, 0, 0,
                0, 0, 0, 0, List.of());
    }

    /** Extended cuboid constructor. */
    public Zone(String id, String name, ZoneType type,
                String world, int priority, String cityName,
                int minX, int minY, int minZ,
                int maxX, int maxY, int maxZ) {
        this(id, name, type, world, Shape.CUBOID, priority, cityName,
                minX, minY, minZ, maxX, maxY, maxZ,
                0, 0, 0, 0, List.of());
    }

    /** Radial ring constructor. */
    public Zone(String id, String name, ZoneType type,
                String world, int priority, String cityName,
                int centerX, int centerZ, int innerRadius, int outerRadius) {
        this(id, name, type, world, Shape.RADIAL, priority, cityName,
                0, 0, 0, 0, 0, 0,
                centerX, centerZ, innerRadius, outerRadius, List.of());
    }

    /** Polygon constructor. */
    public Zone(String id, String name, ZoneType type,
                String world, int priority, String cityName,
                int minY, int maxY, List<PolygonPoint> polygonPoints) {
        this(id, name, type, world, Shape.POLYGON, priority, cityName,
                computeMinX(polygonPoints), minY, computeMinZ(polygonPoints),
                computeMaxX(polygonPoints), maxY, computeMaxZ(polygonPoints),
                0, 0, 0, 0, polygonPoints);
    }

    private Zone(String id, String name, ZoneType type,
                 String world, Shape shape, int priority, String cityName,
                 int minX, int minY, int minZ, int maxX, int maxY, int maxZ,
                 int centerX, int centerZ, int innerRadius, int outerRadius,
                 List<PolygonPoint> polygonPoints) {
        this.id = id;
        this.name = name;
        this.type = type;
        this.world = world;
        this.shape = shape;
        this.priority = priority;
        this.cityName = cityName;
        this.minX = Math.min(minX, maxX);
        this.minY = Math.min(minY, maxY);
        this.minZ = Math.min(minZ, maxZ);
        this.maxX = Math.max(minX, maxX);
        this.maxY = Math.max(minY, maxY);
        this.maxZ = Math.max(minZ, maxZ);
        this.centerX = centerX;
        this.centerZ = centerZ;
        this.innerRadius = Math.max(0, innerRadius);
        this.outerRadius = Math.max(this.innerRadius, outerRadius);
        this.polygonPoints = polygonPoints == null ? List.of() : List.copyOf(polygonPoints);
    }

    public boolean contains(Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        if (shape == Shape.GLOBAL) return false;
        if (world == null || !loc.getWorld().getName().equalsIgnoreCase(world)) return false;
        return switch (shape) {
            case CUBOID -> containsCuboid(loc);
            case RADIAL -> containsRadial(loc);
            case POLYGON -> containsPolygon(loc);
            case GLOBAL -> false;
        };
    }

    private boolean containsCuboid(Location loc) {
        int x = loc.getBlockX();
        int y = loc.getBlockY();
        int z = loc.getBlockZ();
        return x >= minX && x <= maxX
                && y >= minY && y <= maxY
                && z >= minZ && z <= maxZ;
    }

    private boolean containsRadial(Location loc) {
        long dx = (long) loc.getBlockX() - centerX;
        long dz = (long) loc.getBlockZ() - centerZ;
        double distance = Math.sqrt(dx * dx + dz * dz);
        return distance >= innerRadius && distance <= outerRadius;
    }

    private boolean containsPolygon(Location loc) {
        if (polygonPoints.size() < 3) return false;
        int y = loc.getBlockY();
        if (y < minY || y > maxY) return false;
        int x = loc.getBlockX();
        int z = loc.getBlockZ();
        if (x < minX || x > maxX || z < minZ || z > maxZ) return false;
        return pointInPolygon(x + 0.5D, z + 0.5D);
    }

    private boolean pointInPolygon(double px, double pz) {
        boolean inside = false;
        int n = polygonPoints.size();
        for (int i = 0, j = n - 1; i < n; j = i++) {
            double xi = polygonPoints.get(i).getX() + 0.5D;
            double zi = polygonPoints.get(i).getZ() + 0.5D;
            double xj = polygonPoints.get(j).getX() + 0.5D;
            double zj = polygonPoints.get(j).getZ() + 0.5D;

            boolean intersects = ((zi > pz) != (zj > pz))
                    && (px < ((xj - xi) * (pz - zi) / ((zj - zi) == 0.0D ? 1.0E-9D : (zj - zi)) + xi));
            if (intersects) inside = !inside;
        }
        return inside;
    }

    public double distanceToCenterSquared(Location loc) {
        if (loc == null) return Double.MAX_VALUE;
        long dx = (long) loc.getBlockX() - centerX;
        long dz = (long) loc.getBlockZ() - centerZ;
        return (double) dx * dx + (double) dz * dz;
    }

    public double footprintMeasure() {
        return switch (shape) {
            case CUBOID -> (double) (maxX - minX + 1) * (double) (maxZ - minZ + 1);
            case RADIAL -> Math.PI * ((double) outerRadius * (double) outerRadius - (double) innerRadius * (double) innerRadius);
            case POLYGON -> polygonArea();
            case GLOBAL -> Double.MAX_VALUE;
        };
    }

    private double polygonArea() {
        if (polygonPoints.size() < 3) return Double.MAX_VALUE;
        long sum = 0L;
        for (int i = 0; i < polygonPoints.size(); i++) {
            PolygonPoint a = polygonPoints.get(i);
            PolygonPoint b = polygonPoints.get((i + 1) % polygonPoints.size());
            sum += (long) a.getX() * b.getZ() - (long) b.getX() * a.getZ();
        }
        return Math.abs(sum) / 2.0D;
    }

    private static int computeMinX(List<PolygonPoint> points) {
        return points == null || points.isEmpty() ? 0 : points.stream().mapToInt(PolygonPoint::getX).min().orElse(0);
    }

    private static int computeMaxX(List<PolygonPoint> points) {
        return points == null || points.isEmpty() ? 0 : points.stream().mapToInt(PolygonPoint::getX).max().orElse(0);
    }

    private static int computeMinZ(List<PolygonPoint> points) {
        return points == null || points.isEmpty() ? 0 : points.stream().mapToInt(PolygonPoint::getZ).min().orElse(0);
    }

    private static int computeMaxZ(List<PolygonPoint> points) {
        return points == null || points.isEmpty() ? 0 : points.stream().mapToInt(PolygonPoint::getZ).max().orElse(0);
    }

    public boolean isGlobal() { return shape == Shape.GLOBAL; }
    public boolean hasBounds() { return shape == Shape.CUBOID || shape == Shape.POLYGON; }
    public boolean isRadial() { return shape == Shape.RADIAL; }
    public boolean isCuboid() { return shape == Shape.CUBOID; }
    public boolean isPolygon() { return shape == Shape.POLYGON; }
    public boolean isPropertyZone() { return id != null && id.toLowerCase(Locale.ROOT).startsWith("prop_"); }

    public String getId() { return id; }
    public String getName() { return name; }
    public ZoneType getType() { return type; }
    public String getWorld() { return world; }
    public Shape getShape() { return shape; }
    public int getPriority() { return priority; }
    public String getCityName() { return cityName; }
    public int getMinX() { return minX; }
    public int getMinY() { return minY; }
    public int getMinZ() { return minZ; }
    public int getMaxX() { return maxX; }
    public int getMaxY() { return maxY; }
    public int getMaxZ() { return maxZ; }
    public int getCenterX() { return centerX; }
    public int getCenterZ() { return centerZ; }
    public int getInnerRadius() { return innerRadius; }
    public int getOuterRadius() { return outerRadius; }
    public List<PolygonPoint> getPolygonPoints() { return new ArrayList<>(polygonPoints); }
}
