package swordpilot;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.PriorityQueue;
import java.util.function.BiFunction;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class TerrainRoute {
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final double[] HEIGHTS = {0, -0.5, 0.5, -1, 1};
    private final ArrayDeque<Vec3> points = new ArrayDeque<>();
    private Vec3 destination;
    private int nextSearch;

    void reset() {
        points.clear();
        nextSearch = 0;
        destination = null;
    }

    Vec3 next(Ground ground, Vec3 start, Vec3 target, int tick) {
        while (!points.isEmpty() && points.peek().distanceToSqr(start) <= 0.17) points.remove();
        boolean changed = destination == null || destination.distanceToSqr(target) > 4;
        if (tick >= nextSearch && (changed || points.isEmpty())) {
            points.clear();
            points.addAll(search(start, target, ground::edge));
            destination = target;
            nextSearch = tick + 10;
        }
        if (points.size() > 1) {
            var candidates = points.iterator();
            candidates.next();
            Vec3 second = candidates.next();
            Vec3 shortcut = ground.edge(start, second);
            if (shortcut != null && Math.abs(shortcut.y - second.y) < 0.2) points.remove();
        }
        return points.peek();
    }

    private record Cell(int x, int y, int z) {
        Cell(Vec3 position) {
            this(Mth.floor(position.x), (int) Math.round(position.y * 4), Mth.floor(position.z));
        }
    }

    private record Node(Vec3 position, Node previous, double cost, double priority) {}

    static List<Vec3> search(Vec3 start, Vec3 target, BiFunction<Vec3, Vec3, Vec3> edge) {
        var queue = new PriorityQueue<Node>(Comparator.comparingDouble(Node::priority));
        var visited = new HashMap<Cell, Double>();
        Node root = new Node(start, null, 0, estimate(start, target));
        Node best = root;
        queue.add(root);
        for (int expanded = 0; !queue.isEmpty() && expanded < 420; ) {
            Node current = queue.remove();
            Cell cell = new Cell(current.position);
            if (current.previous != null && current.cost > visited.getOrDefault(cell, Double.MAX_VALUE)) continue;
            expanded++;
            double remaining = estimate(current.position, target);
            if (remaining < estimate(best.position, target)) best = current;
            if (remaining < 1.2 && current.previous != null) {
                best = current;
                break;
            }
            for (int[] side : SIDES) {
                Vec3 probe = new Vec3(cell.x + side[0] + 0.5, current.position.y, cell.z + side[1] + 0.5);
                if (probe.subtract(start).horizontalDistanceSqr() > 18 * 18) continue;
                Vec3 next = edge.apply(current.position, probe);
                if (next == null || next.distanceToSqr(start) < 0.16) continue;
                double cost = current.cost + next.subtract(current.position).horizontalDistance()
                        + Math.abs(next.y - current.position.y) * 0.7;
                Cell key = new Cell(next);
                if (cost >= visited.getOrDefault(key, Double.MAX_VALUE)) continue;
                visited.put(key, cost);
                queue.add(new Node(next, current, cost, cost + estimate(next, target)));
            }
        }
        var path = new ArrayList<Vec3>();
        for (Node node = best; node.previous != null; node = node.previous) path.addFirst(node.position);
        return path;
    }

    private static double estimate(Vec3 position, Vec3 target) {
        return position.subtract(target).horizontalDistance() + Math.abs(position.y - target.y) * 0.8;
    }

    static final class Ground {
        private final ClientLevel level;
        private final LocalPlayer player;
        private final AABB body;

        Ground(ClientLevel level, LocalPlayer player) {
            this.level = level;
            this.player = player;
            body = player.getBoundingBox().move(player.position().scale(-1)).deflate(0.001);
        }

        Vec3 floor(Vec3 point) {
            BlockPos block = BlockPos.containing(point);
            if (!level.hasChunkAt(block) || level.getFluidState(block).is(FluidTags.LAVA)) return null;
            for (double offset : HEIGHTS) {
                Vec3 feet = point.add(0, offset, 0);
                AABB support = new AABB(feet.x - 0.14, feet.y - 0.062, feet.z - 0.14,
                        feet.x + 0.14, feet.y - 0.001, feet.z + 0.14);
                if (hitsBlock(support) && !hitsBlock(body.move(feet))) return feet;
            }
            return null;
        }

        Vec3 edge(Vec3 from, Vec3 toward) {
            Vec3 delta = toward.subtract(from);
            int samples = Math.max(1, Mth.ceil(delta.horizontalDistance() / 0.39));
            Vec3 last = from;
            for (int index = 1; index <= samples; index++) {
                double fraction = (double) index / samples;
                Vec3 feet = floor(new Vec3(from.x + delta.x * fraction, last.y, from.z + delta.z * fraction));
                if (feet == null || Math.abs(feet.y - from.y) > 1.01) return null;
                if (feet.y - last.y > 0.5 && hitsBlock(body.move(last.add(0, 1.05, 0)))) return null;
                last = feet;
            }
            return last;
        }

        private boolean hitsBlock(AABB box) {
            return level.getBlockCollisions(player, box).iterator().hasNext();
        }
    }
}
