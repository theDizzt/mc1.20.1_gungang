package dev.gungang.acoustics.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.gungang.acoustics.server.DarkMoon;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * The 40 만월 domain (the 20x20x20 cube around its owner) drawn on the client instead of sparse dust: glowing edge
 * beams with a soft halo, a faint tinted skin with a 2-block grid on every face, and a scan band rising up the walls.
 * It unfolds from the owner when cast and blinks through its last three seconds.
 */
final class DarkMoonDomain {
    private static final int HALF=10, EDGE=0xA9C4FF, SKIN=0x597BEE, CORE=0xE6EEFF;

    private DarkMoonDomain() { }

    /** centre: the owner's feet relative to the camera; remaining: ticks until the domain ends. */
    static void render(VertexConsumer out, Matrix4f m, Vec3 centre, double remaining, double now) {
        double age = DarkMoon.DOMAIN_TICKS - remaining;
        if (remaining <= 0 || age < 0) return;
        float open = (float) Math.min(1, age / 6), ease = 1 - (1 - open) * (1 - open) * (1 - open);
        double h = HALF * ease;
        float fade = (float) Math.min(1, age / 4);
        if (remaining < 60) fade *= .6f + .4f * (float) Math.abs(Math.cos(now * Math.PI / (remaining < 20 ? 3 : 6)));
        double pulse = .85 + .15 * Math.sin(now * .25);
        double x0 = centre.x - h, x1 = centre.x + h, y0 = centre.y - h, y1 = centre.y + h, z0 = centre.z - h, z1 = centre.z + h;

        // Skin: a faint tint on all six faces, a little stronger on the far side of the camera so the walls read from inside.
        int skin = (int) (24 * fade * pulse);
        Vec3[] c = new Vec3[8];
        for (int i = 0; i < 8; i++) c[i] = new Vec3((i & 1) == 0 ? x0 : x1, (i & 2) == 0 ? y0 : y1, (i & 4) == 0 ? z0 : z1);
        int[][] faces = {{0, 1, 3, 2}, {4, 6, 7, 5}, {0, 4, 5, 1}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 5, 7, 3}};
        for (var f : faces) quad(out, m, c[f[0]], c[f[1]], c[f[2]], c[f[3]], SKIN, skin);

        // Grid every 2 blocks on each face.
        int grid = (int) (55 * fade * pulse);
        double t = .035;
        for (int axis = 0; axis < 3; axis++) for (int side = 0; side < 2; side++) {
            double plane = side == 0 ? -h : h;
            for (int along = 0; along < 3; along++) {
                if (along == axis) continue;
                for (int k = -HALF + 2; k <= HALF - 2; k += 2) {
                    double at = k * ease;
                    line(out, m, centre, axis, plane, along, at, h, t, SKIN, grid);
                }
            }
        }

        // Scan band rising up the four walls every two seconds.
        double scan = -h + ((now % 40) / 40) * 2 * h;
        int band = (int) (70 * fade);
        for (int axis : new int[]{0, 2}) for (int side = 0; side < 2; side++) {
            double plane = side == 0 ? -h : h;
            int along = axis == 0 ? 2 : 0;
            ring(out, m, centre, axis, plane, along, scan, h, band);
        }

        // Edges: a wide soft halo and a bright core.
        for (int i = 0; i < 8; i++) for (int bit : new int[]{1, 2, 4}) if ((i & bit) == 0) {
            Vec3 a = c[i], b = c[i | bit];
            beam(out, m, a, b, bit, .32 * ease, EDGE, (int) (60 * fade * pulse));
            beam(out, m, a, b, bit, .09, CORE, (int) (220 * fade));
        }
    }

    /** A grid line on the face normal to `axis` at `plane`, running across `along`'s perpendicular, at offset `at` along `along`. */
    private static void line(VertexConsumer out, Matrix4f m, Vec3 centre, int axis, double plane, int along, double at, double h, double t, int color, int alpha) {
        int run = 3 - axis - along;
        Vec3 a = point(centre, axis, plane, along, at - t, run, -h), b = point(centre, axis, plane, along, at + t, run, -h);
        Vec3 d = point(centre, axis, plane, along, at - t, run, h), e = point(centre, axis, plane, along, at + t, run, h);
        quad(out, m, a, b, e, d, color, alpha);
    }

    /** The scan band on one wall: a horizontal strip whose alpha fades above and below. */
    private static void ring(VertexConsumer out, Matrix4f m, Vec3 centre, int axis, double plane, int along, double y, double h, int alpha) {
        double band = .7;
        double lo = Math.max(-h, y - band), hi = Math.min(h, y + band);
        if (hi <= lo) return;
        Vec3 a = point(centre, axis, plane, along, -h, 1, lo), b = point(centre, axis, plane, along, h, 1, lo);
        Vec3 mid0 = point(centre, axis, plane, along, -h, 1, Math.max(lo, Math.min(hi, y))), mid1 = point(centre, axis, plane, along, h, 1, Math.max(lo, Math.min(hi, y)));
        Vec3 d = point(centre, axis, plane, along, -h, 1, hi), e = point(centre, axis, plane, along, h, 1, hi);
        gradient(out, m, a, b, mid1, mid0, EDGE, 0, alpha);
        gradient(out, m, mid0, mid1, e, d, EDGE, alpha, 0);
    }

    /** A point with coordinate `plane` on axis, `u` on axis2, `v` on axis3, around centre. */
    private static Vec3 point(Vec3 centre, int axis, double plane, int axis2, double u, int axis3, double v) {
        double[] p = {centre.x, centre.y, centre.z};
        p[axis] += plane; p[axis2] += u; p[axis3] += v;
        return new Vec3(p[0], p[1], p[2]);
    }

    /** Two crossed quads along an axis-aligned edge, so it reads as a solid beam from any side. */
    private static void beam(VertexConsumer out, Matrix4f m, Vec3 a, Vec3 b, int bit, double width, int color, int alpha) {
        double w = width / 2;
        Vec3 u = bit == 1 ? new Vec3(0, w, 0) : new Vec3(w, 0, 0), v = bit == 4 ? new Vec3(0, w, 0) : new Vec3(0, 0, w);
        quad(out, m, a.subtract(u), b.subtract(u), b.add(u), a.add(u), color, alpha);
        quad(out, m, a.subtract(v), b.subtract(v), b.add(v), a.add(v), color, alpha);
    }

    private static void quad(VertexConsumer out, Matrix4f m, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color, int alpha) {
        gradient(out, m, a, b, c, d, color, alpha, alpha);
    }

    /** a, b at the first alpha, c, d at the second. */
    private static void gradient(VertexConsumer out, Matrix4f m, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color, int first, int second) {
        if (first <= 0 && second <= 0) return;
        vertex(out, m, a, color, first); vertex(out, m, b, color, first); vertex(out, m, c, color, second); vertex(out, m, d, color, second);
    }

    private static void vertex(VertexConsumer out, Matrix4f m, Vec3 v, int color, int alpha) {
        out.vertex(m, (float) v.x, (float) v.y, (float) v.z).color(color >> 16 & 255, color >> 8 & 255, color & 255, Math.max(0, Math.min(255, alpha))).endVertex();
    }
}
