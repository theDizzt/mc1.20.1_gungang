package dev.gungang.acoustics.server;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 스포트라이트 (tower module "spotlight") lighting: invisible light blocks (level 15) laid in a grid over the ground
 * around every standing tower, so the night around the base is lit. Only air is used and only blocks it placed itself
 * (still light blocks) are taken away again: when the module is off (blackout), a tower falls, or the match closes.
 */
final class BaseDefenseSpotlight {
    /** Grid spacing between lights (blocks): a full-level light every few blocks keeps the ground near daylight. */
    private static final int STEP = 5;
    /** How far above / below the tower the ground is searched for each light. */
    private static final int SEARCH = 8;
    private final ServerLevel level;
    /** Placed light positions, by tower index. */
    private final Map<Integer, List<BlockPos>> placed = new HashMap<>();
    private final Map<Integer, Double> radii = new HashMap<>();

    BaseDefenseSpotlight(ServerLevel level) { this.level = level; }

    /** Lights the standing towers when on (with the given radius), and takes the lights of fallen towers or all of them away. */
    void update(List<BaseDefenseObjectives.Site> sites, boolean on, double radius) {
        for (var site : sites) {
            boolean lit = on && site.health > 0;
            Double was = radii.get(site.index);
            if (lit && (was == null || was != radius)) { clear(site.index); light(site, radius); }
            else if (!lit && was != null) clear(site.index);
        }
        if (on) for (var site : sites) if (site.health > 0) beam(site);
    }

    private void light(BaseDefenseObjectives.Site site, double radius) {
        var list = new ArrayList<BlockPos>();
        int r = (int) Math.ceil(radius);
        var centre = site.block;
        BlockState light = Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 15);
        for (int dx = -r; dx <= r; dx += STEP) for (int dz = -r; dz <= r; dz += STEP) {
            if (dx * dx + dz * dz > radius * radius) continue;
            var spot = ground(centre.offset(dx, 0, dz));
            if (spot == null) continue;
            if (level.setBlock(spot, light, 3)) list.add(spot);
        }
        placed.put(site.index, list);
        radii.put(site.index, radius);
    }

    /** The first air block two above solid ground in the column, searched from above the tower down. */
    private BlockPos ground(BlockPos column) {
        if (!level.isLoaded(column)) return null;
        for (int dy = SEARCH; dy >= -SEARCH; dy--) {
            BlockPos at = column.offset(0, dy, 0), below = at.below();
            if (level.getBlockState(at).isAir() && level.getBlockState(at.above()).isAir() && !level.getBlockState(below).isAir()
                    && level.getBlockState(below).isCollisionShapeFullBlock(level, below)) {
                var spot = at.above();
                return level.getBlockState(spot).isAir() ? spot : at;
            }
        }
        return null;
    }

    /** A light shaft over the tower, so the module reads as a lamp. */
    private void beam(BaseDefenseObjectives.Site site) {
        var p = site.position;
        level.sendParticles(ParticleTypes.END_ROD, p.x, p.y + 3.5, p.z, 4, .25, .6, .25, .01);
    }

    private void clear(int index) {
        var list = placed.remove(index);
        radii.remove(index);
        if (list == null) return;
        for (var pos : list) if (level.isLoaded(pos) && level.getBlockState(pos).is(Blocks.LIGHT)) level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
    }

    void close() { for (var index : List.copyOf(placed.keySet())) clear(index); }
}
