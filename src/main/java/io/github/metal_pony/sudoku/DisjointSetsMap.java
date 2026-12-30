package io.github.metal_pony.sudoku;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedList;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.function.Consumer;

import static io.github.metal_pony.sudoku.Constants.*;

/**
* [EXPERIMENTAL] A map structure for disjoint unavoidable sets for sudoku.
*/
public class DisjointSetsMap extends SetArray<Mask> {
    static class DjNode {
        // The number of UAs this mask contains
        int n;
        Mask mask;
        DjNode() {
            this(0, new Mask());
        }
        DjNode(DjNode other) {
            this(other.n, new Mask(other.mask));
        }
        DjNode(int n, Mask mask) {
            this.n = n;
            this.mask = mask;
        }
        List<DjNode> nexts(List<Mask> maskPool) {
            List<DjNode> nexts = new ArrayList<>();
            for (Mask maybeNext : maskPool) {
                if (!mask.intersects(maybeNext)) {
                    nexts.add(new DjNode(n + 1, new Mask(mask).add(maybeNext)));
                }
            }
            return nexts;
        }
        void nexts(Collection<Mask> maskPool, Consumer<DjNode> callback) {
            for (Mask maybeNext : maskPool) {
                if (!mask.intersects(maybeNext)) {
                    callback.accept(new DjNode(n + 1, new Mask(mask).add(maybeNext)));
                }
            }
        }
    }

    Sudoku grid;

    /**
    * Creates a new DisjointSetsMap.
    */
    public DisjointSetsMap() {
        super(SPACES);
    }

    /**
     * Adds all masks in this setmap to the one given.
     * @param other Another DisjointSetsMap to add items into.
     */
    public void dumpTo(DisjointSetsMap other) {
        for (int i = length - 1; i > 0; i--) {
            if (!list.get(i).isEmpty()) {
                for (Mask item : list.get(i)) {
                    other.add(item, i);
                }
                list.get(i).clear();
            }
        }
        size = 0;
    }

    /**
     * Adds all items in this set that overlap with the given mask to the given setmap.
     * @param mask SudokuMask to check items against for overlap.
     * @param other Another DisjointSetsMap to add overlapping items into.
     */
    public void splitOutOverlapping(Mask mask, DisjointSetsMap other) {
        for (int i = length - 1; i > 0; i--) {
            final int _i = i;
            list.get(i).removeIf(item -> {
                boolean intersects = mask.intersects(item);
                if (intersects) {
                    other.add(item, _i);
                    size--;
                }
                return intersects;
            });
        }
    }

    /**
     * Builds the disjoint sets from the given sieve.
     * @param sieve SudokuSieve used to initialize this setsmap.
     */
    public void build(SudokuSieve sieve) {
        Set<Mask> items = sieve.items();

        Queue<DjNode> q = new LinkedList<>();
        for (Mask m : items) {
            DjNode node = new DjNode(1, new Mask(m));
            q.offer(node);
            add(node.mask, node.n);
            // System.out.printf("[%d] [%2d] %s\n", size() - 1, node.n, grid.filterStr(node.mask));
        }

        while (!q.isEmpty()) {
            DjNode curNode = q.poll();

            curNode.nexts(items, nextNode -> {
                if (add(nextNode.mask, nextNode.n)) {
                    // System.out.printf("[%d] [%2d] %s\n", size() - 1, nextNode.n, grid.filterStr(nextNode.mask));
                    q.offer(nextNode);
                }
            });
        }
    }

    /**
     * Gets the largest mask in this set that does not overlap with the given mask.
     * @param mask Mask to check this set's items against for overlap.
     * @return Mask from this set that does not overlap with the given mask.
     */
    public Mask largestNonOverlapping(Mask mask) {
        for (int i = length - 1; i > 0; i--) {
            Set<Mask> set = list.get(i);
            if (!set.isEmpty()) {
                for (Mask item : set) {
                    if (!mask.intersects(item)) {
                        return new Mask(item);
                    }
                }
            }
        }
        return null;
    }

    /**
     * Gets the smallest mask in this set that does not overlap with the given mask.
     * @param mask Mask to check this set's items against for overlap.
     * @return Mask from this set that does not overlap with the given mask.
     */
    public int minToSatisfy(Mask mask) {
        // int bc = mask.bitCount();
        for (int i = length - 1; i > 0; i--) {
            Set<Mask> set = list.get(i);
            if (!set.isEmpty()) {
                for (Mask item : set) {
                    if (!mask.intersects(item)) {
                        return i;
                    }
                }
            }
        }
        return 0;
    }
}
