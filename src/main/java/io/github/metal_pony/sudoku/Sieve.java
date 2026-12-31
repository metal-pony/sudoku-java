package io.github.metal_pony.sudoku;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;

import static io.github.metal_pony.sudoku.Constants.*;

/**
 * Maintains a collection of unavoidable sets for a given sudoku solution.
 *
 * Can be useful in puzzle searching by providing a fail-fast
 * check against a given puzzle mask.
 */
public class Sieve {
    /**
     * Gets a byte array representation of this sieve.
     * Organized as such:
     * <ul>
     * <li>81 bytes: Sudoku digit data</li>
     * <li>4 bytes (int): Sieve size</li>
     * <li>every 11-byte block after: Sieve items</li>
     * </ul>
     * @return New byte array containing sieve data.
     */
    public byte[] toByteArray() {
        // config + size + (item * size)
        int nb = 81 + 4 + 11 * size;
        byte[] b = new byte[nb];
        int i = 0;

        // Config digits
        System.arraycopy(_config.toByteArray(), 0, b, i, SPACES);
        i += SPACES;

        // Size
        b[i++] = (byte)((size >> 24) & 0xff);
        b[i++] = (byte)((size >> 16) & 0xff);
        b[i++] = (byte)((size >> 8) & 0xff);
        b[i++] = (byte)(size & 0xff);

        // Items
        for (Mask item : items()) {
            System.arraycopy(item.toByteArray(), 0, b, i, Mask.NUM_BYTES);
            i += Mask.NUM_BYTES;
        }

        return b;
    }

    /**
     * Creates a new Sieve for the given data.
     * @param bytes Array containing data to populate the sieve.
     * @throws IllegalArgumentException If the given sudoku is not full and valid.
     */
    public Sieve(byte[] bytes) {
        if (bytes.length < 81) {
            throw new IllegalArgumentException("bytes too small");
        }
        int[] configDigits = new int[SPACES];
        int i = 0;
        for (; i < SPACES; i++) {
            configDigits[i] = bytes[i];
        }
        Sudoku config = new Sudoku(configDigits);
        if (!config.isSolved()) {
            throw new IllegalArgumentException("could not create sieve for malformed grid");
        }

        this._config = config;
        this.board = configDigits;
        this._itemGroupsByBitCount = new ArrayList<>(SPACES + 1);
        for (int n = 0; n <= SPACES; n++) {
            this._itemGroupsByBitCount.add(n, new ItemGroup(n));
        }

        int numItems = 0;
        for (int j = i; j < i + 4; j++) {
            numItems = (numItems << 8) | (bytes[j] & 0xff);
        }
        i += 4;

        int NUM_BYTES = Mask.NUM_BYTES;
        byte[] itemBytes = new byte[NUM_BYTES];
        for (int n = 0; n < numItems; n++) {
            System.arraycopy(bytes, i, itemBytes, 0, NUM_BYTES);
            rawAdd(new Mask(new BigInteger(itemBytes)));
            i += NUM_BYTES;
        }
    }

    /**
     * Determines if the given mask `m` has at least one overlapping bit set with each
     * of the elements in the given items collection.
     * @param items Masks to check the mask against.
     * @param m Mask to check satisfies the given items.
     * @return True if `m` has bit(s) overlapping with each item.
     */
    public static boolean maskSatisfiesSieve(Collection<Mask> items, Mask m) {
        for (Mask i : items) {
            if (!i.intersects(m)) {
                return false;
            }
        }
        return true;
    }

    private static class ItemGroup {
        final int order;
        final TreeSet<Mask> items;
        ItemGroup(int order) {
            this.order = order;
            this.items = new TreeSet<>();
        }
    }

    private final Sudoku _config;
    private final int[] board;
    private int size;
    private final ArrayList<ItemGroup> _itemGroupsByBitCount;

    /**
     * Creates a new Sieve for the given sudoku configuration.
     * @param config Full and valid sudoku.
     * @throws IllegalArgumentException If the given sudoku is not full and valid.
     */
    public Sieve(Sudoku config) {
        if (!config.isSolved()) {
            throw new IllegalArgumentException("could not create sieve for malformed grid");
        }

        this.board = config.toArray();
        this._config = new Sudoku(this.board);
        this._itemGroupsByBitCount = new ArrayList<>(SPACES + 1);
        for (int n = 0; n <= SPACES; n++) {
            this._itemGroupsByBitCount.add(n, new ItemGroup(n));
        }
    }

    /**
     * Creates a new Sieve that as a copy of the one given.
     * @param other Sieve to copy.
     */
    public Sieve(Sieve other) {
        this(other.config());
        other.items().forEach(this::rawAdd);
    }

    /**
     * Gets the number of items in this Sieve.
     * @return Number of items in the sieve.
     */
    public int size() {
        return size;
    }

    /**
     * Gets whether this Sieve contains no items.
     * @return Whether the sieve contains no items.
     */
    public boolean isEmpty() {
        return size == 0;
    }

    /**
     * Gets the solution associated with this Sieve.
     * @return A new Sudoku instance containing the solution.
     */
    public Sudoku config() {
        return new Sudoku(_config);
    }

    /**
     * Creates and returns a new Set populated with this Sieve's items.
     * @return A new Set containing copies of this sieve's items.
     */
    public Set<Mask> items() {
        return items(new HashSet<>(size));
    }

    /**
     * Populates a Set with copies of this sieve's items.
     * This method is synchronized by the instance lock shared
     * among all other mutating methods.
     * @param set A Set to copy items into.
     * @return The given set, for convenience.
     */
    public synchronized Set<Mask> items(Set<Mask> set) {
        for (ItemGroup group : _itemGroupsByBitCount) {
            for (Mask item : group.items) {
                set.add(new Mask(item));
            }
        }
        return set;
    }

    /**
     * Populates a list with copies of this sieve's items.
     * This method is synchronized by the instance lock shared
     * among all other mutating methods.
     * @param list A List to copy items into.
     * @return The given set, for convenience.
     */
    public synchronized List<Mask> items(List<Mask> list) {
        for (ItemGroup group : _itemGroupsByBitCount) {
            for (Mask item : group.items) {
                list.add(new Mask(item));
            }
        }
        return list;
    }

    /**
     * Maps sudoku cell indices to the number of times the cell appears among sieve items.
     * This method is synchronized by the instance lock shared
     * among all other mutating methods.
     * @return A new array containing the number of times each cell is included
     * among sieve items.
     */
    public synchronized int[] reductionMatrix() {
        return reductionMatrix(new int[SPACES]);
    }

    /**
     * Maps sudoku cell indices to the number of times the cell appears among sieve items.
     * This method is synchronized by the instance lock shared
     * among all other mutating methods.
     * @param arr Array container to copy into; must be length 81.
     * @return The given array, for convenience.
     */
    public synchronized int[] reductionMatrix(int[] arr) {
        if (arr.length != SPACES) {
            throw new IllegalArgumentException("arr improper length");
        }
        Arrays.fill(arr, 0);
        for (Mask item : items()) {
            for (int i : item.toIndices()) {
                arr[i]++;
            }
        }
        return arr;
    }

    /**
     * Creates a new Sieve that is a copy of this one including its items, and hooks
     * the rawAdd method such that any items added to the clone will also be added to this.
     * @return A copy of this Sieve.
     */
    public Sieve getClone() {
        Sieve master = this;
        return new Sieve(master) {
            @Override
            public boolean rawAdd(Mask item) {
                boolean result = super.rawAdd(item);
                if (result) master.rawAdd(item);
                return result;
            }
        };
    }

    /**
     * Gets the first item in the sieve. Items are organized primarily by
     * their number of bits set, ascending, so the first items should have
     * the least number of bits set.
     * @return The first item in the sieve; null if the sieve is empty.
     */
    public synchronized Mask first() {
        for (ItemGroup group : _itemGroupsByBitCount) {
            if (group.items.size() > 0) {
                return new Mask(group.items.first());
            }
        }
        return null;
    }

    /**
     * Finds the first sieve item that is not satisfied by the given mask.
     * @param mask Mask to compare against the sieve items.
     * @return First Sieve item that contains no overlapping bits with mask.
     */
    public synchronized Mask firstNotOverlapping(Mask mask) {
        for (ItemGroup group : _itemGroupsByBitCount) {
            for (Mask item : group.items) {
                if (!mask.intersects(item)) {
                    return new Mask(item);
                }
            }
        }
        return null;
    }

    /**
     * Searches for and returns the first item in the sieve that satifies the given predicate.
     * @param predicate Takes a Mask and returns a boolean.
     * @return The found item; null if no items satisfy the predicate function.
     */
    public synchronized Mask find(Function<Mask,Boolean> predicate) {
        for (ItemGroup group : _itemGroupsByBitCount) {
            if (group.items.isEmpty()) continue;
            for (Mask item : group.items) {
                Mask _item = new Mask(item);
                if (predicate.apply(_item)) {
                    return _item;
                }
            }
        }
        return null;
    }

    /**
     * Retrieves the group associated with the given bitCount.
     * @param bitCount Number of bits set in masks associated with the ItemGroup.
     * @return ItemGroup associated with the bitCount.
     */
    ItemGroup groupForBitCount(int bitCount) {
        return _itemGroupsByBitCount.get(bitCount);
    }

    /**
     * Gets a list of items associated with the given bitCount.
     * @param bitCount Number of bits set in masks associated with the Sieve items.
     * @return A new List containing copies of the sieve items associated with the number of clues.
     * @throws IllegalArgumentException If numClues is out of range.
     */
    public List<Mask> getItemByNumClues(int bitCount) {
        if (bitCount < 0 || bitCount > SPACES) {
            throw new IllegalArgumentException("Invalid number of clues");
        }
        List<Mask> results = new ArrayList<>();
        synchronized (this) {
            for (Mask item : groupForBitCount(bitCount).items) {
                results.add(new Mask(item));
            }
        }
        return results;
    }

    /**
     * Generates a number of unavoidable sets using the digit-combos(2) technique.
     */
    public void seed() {
        seed(2);
    }

    /**
     * Generates a number of unavoidable sets using the digit-combos(level) technique.
     * @param level (2 to 4 recommended) Number of digits associated with the digitCombos
     * mask generation.
     */
    public void seed(int level) {
        digitCombos(level).forEach(this::searchForUAs);
    }

    /**
     * Generates a number of unavoidable sets using digit and area combinations.
     * @param level (2 to 4 recommended) Number of digits or areas associated with combos.
     * @param threads Number of threads to use.
     */
    public void seed(int level, int threads) {
        List<Runnable> seedWork = new ArrayList<>();
        Sieve master = this;
        fullPrintCombos(level).forEach(mask -> {
            seedWork.add(() -> {
                // The synchronization of isDerivative and rawAdd is a bottleneck
                // (rawAdd is blocked during item iteration in isDerivative),
                // To alleviate this, each combo mask search is done with a separate sieve.
                // rawAdd is hooked back into the original sieve, which is a negligent bottleneck.
                Sieve sieve = new Sieve(master._config) {
                    @Override
                    public boolean rawAdd(Mask item) {
                        boolean result = super.rawAdd(item);
                        if (result) master.rawAdd(item);
                        return result;
                    }
                };
                sieve.searchForUAs(mask);
            });
        });
        Main.runWithThreads(seedWork, threads);
    }

    /**
     * Generates a List of Mask. Each mask is a puzzle filter for a combination
     * of sudoku board areas (rows, columns, or regions). Level determines how
     * many areas are used to build the filter masks. For example, when
     * <code>level = 2</code>, the generated List will contain all combinations
     * of 2 rows, combos of 2 columns, and combos of 2 regions.
     *
     * Note: This does not mix area types together within the same masks.
     *
     * @param level (Bounds: [1, 8]) Number of areas in each generated mask.
     * @return List of Mask.
     */
    // TODO These can be precompiled on class load
    public List<Mask> areaCombos(int level) {
        if (level < 1 || level > DIGITS - 1) throw new IllegalArgumentException("Invalid level");

        List<Mask> combos = new ArrayList<>();
        for (int combo : DIGIT_COMBOS_MAP[level]) {
            Mask rowMask = new Mask();
            Mask colMask = new Mask();
            Mask regionMask = new Mask();

            for (int ci = 0; ci < SPACES; ci++) {
                if ((combo & (1 << Sudoku.cellRow(ci))) > 0) {
                    rowMask.setBit(ci);
                }
                if ((combo & (1 << Sudoku.cellCol(ci))) > 0) {
                    colMask.setBit(ci);
                }
                if ((combo & (1 << Sudoku.cellRegion(ci))) > 0) {
                    regionMask.setBit(ci);
                }
            }

            combos.add(rowMask);
            combos.add(colMask);
            combos.add(regionMask);
        }

        return combos;
    }

    /**
     * Generates a List of Mask. Each mask is a filter for the Solution to remove
     * a combination of digits. Level determines how many digits are remove for each mask.
     * For example, when <code>level = 2</code>, the generated List will contain a mask
     * for filtering out each pair of digits.
     * @param level (Bounds: [1, 8]) Number of digits in each generated mask.
     * @return List of Mask.
     */
    public List<Mask> digitCombos(int level) {
        if (level < 1 || level > DIGITS - 1) throw new IllegalArgumentException("Invalid level");

        List<Mask> combos = new ArrayList<>();
        int[] board = _config.toArray();
        for (int combo : DIGIT_COMBOS_MAP[level]) {
            Mask digMask = new Mask();

            for (int ci = 0; ci < SPACES; ci++) {
                if ((combo & (1 << (board[ci]) - 1)) > 0) {
                    digMask.setBit(ci);
                }
            }

            combos.add(digMask);
        }

        return combos;
    }

    /**
     * Generates both digit and area filter masks associated with the given level.
     * @param level (Bounds: [1, 8]) Number of digits in each generated mask.
     * @return A new List containing all the generated area and digit masks.
     */
    public List<Mask> fullPrintCombos(int level) {
        List<Mask> combos = new ArrayList<>();
        combos.addAll(digitCombos(level));
        combos.addAll(areaCombos(level));
        return combos;
    }

    /**
     * Checks whether the given Mask is an unavoidable set.
     * Masks are Unavoidable Sets when the puzzle they create is (1) not reducible
     * by any Sudoku technique, and (2) each empty cell has at least 2 candidates
     * that when used, make the puzzle a valid sudoku.
     * @param mask Mask representing an unavoidable set.
     * @return True if the mask is an unavoidable set; otherwise false.
     */
    public boolean validate(Mask mask) {
        Sudoku p = _config.filter(new Mask(mask).flip());
        int emptyCells = p.numEmptyCells();
        if (p.isFull() || p.isEmpty()) return false;
        p.reduce();
        if (p.numEmptyCells() != emptyCells) return false;
        return p.doBranchesSolveUniquely();
    }

    /**
     * Checks whether the given Mask is derivative of an existing unavoidable set
     * already in this sieve.
     * @param mask Mask to check.
     * @return True if the mask is covered by an unavoidable set mask in this sieve; otherwise false.
     * Empty masks (0 bitCount are always TRUE).
     */
    public synchronized boolean isDerivative(Mask mask) {
        if (mask.bitCount() == 0) return true;

        for (ItemGroup group : _itemGroupsByBitCount) {
            if (group.items.size() > 0) {
                for (Mask item : group.items) {
                    if (mask.hasBitsSet(item)) {
                        return true;
                    }
                }
            }
        }

        return false;
    }

    /**
     * Adds an item directly into the sieve without validating.
     * @param item Item to add.
     * @return True if the item was added; otherwise false if the item already exists.
     */
    public synchronized boolean rawAdd(Mask item) {
        if (!groupForBitCount(item.bitCount()).items.contains(item)) {
            groupForBitCount(item.bitCount()).items.add(item);
            size++;
            return true;
        }
        return false;
    }

    /**
     * Attempts to add the given unavoidable set to this sieve.
     * A validation step checks it against current elements to block
     * duplicates and supersets (called derivatives) and then verifies
     * it as an unavoidable set.
     *
     * @param item Unavoidable set as a Mask.
     * @return True if the item was verified as a non-duplicate unavoidable set
     * and added to the sieve; otherwise false.
     */
    public boolean add(Mask item) {
        // Note: validate is designed to fail for any derivative,
        // but checking derivatives first is a significant speedup.
        return !isDerivative(item) && validate(item) && rawAdd(item);
    }

    /**
     * Searches the space of the given mask for unavoidable sets.
     *
     * Note: The shape of the search space is directly correlated to
     * the performance of this method. The mask forms a puzzle by erasing
     * digits from the sieve's config, which then undergoes a full solution
     * search along with additional processing for each solution found. If the
     * mask creates a puzzle with a great many solutions, it may take a long
     * time to process.
     *
     * @param searchSpace Indicates puzzle space to search for unavoidable sets.
     * @return Number of items that were added to this sieve.
     */
    public int searchForUAs(Mask searchSpace) {
        int addedCount = 0;
        Sudoku puzzle = _config.filter(new Mask(searchSpace).flip());

        // Collect all solution diffs and sort by bitcount.
        // Diffs with fewest bitcounts are most likely to be the proper unavoidable sets.
        // Validating them is fast.
        // Getting them in first lets the higher bitcount derivatives fail fast.
        List<Mask> diffs = new ArrayList<>();
        puzzle.solutions().forEach(s -> diffs.add(_config.diffMask(s)));
        diffs.sort((m1, m2) -> Integer.compare(m1.bitCount(), m2.bitCount()));
        for (Mask diff : diffs) {
            if (add(diff)) {
                addedCount++;
            }
        }

        return addedCount;
    }

    /**
     * Removes the specific item if it exists in the sieve.
     * @param item Item to remove.
     * @return True if the item was found and removed; otherwise false.
     */
    public synchronized boolean remove(Mask item) {
        if (groupForBitCount(item.bitCount()).items.remove(item)) {
            size--;
            return true;
        }
        return false;
    }

    /**
     * Removes and returns all items that include the given cell index.
     * Items removed are automatically deducted from the reduction matrix.
     * @param cellIndex Cell index.
     * @return A list containing all items that were removed.
     */
    public synchronized List<Mask> removeOverlapping(int cellIndex) {
        return removeOverlapping(cellIndex, new ArrayList<>());
    }

    /**
     * Removes and returns all items that include the given cell index.
     * Items removed are automatically deducted from the reduction matrix.
     * @param cellIndex Cell index.
     * @param removedList A list to add the removed items to.
     * @return The given list for convenience.
     */
    public synchronized List<Mask> removeOverlapping(int cellIndex, List<Mask> removedList) {
        Mask mask = new Mask();
        mask.setBit(cellIndex);
        return removeOverlapping(mask, removedList);
    }

    /**
     * Removes and returns all items that contain overlapping bits with the given mask.
     * Items removed are automatically deducted from the reduction matrix.
     * @param mask Mask compared against Items.
     * @param removedList A list to add the removed items to.
     * @return The given list for convenience.
     */
    public synchronized List<Mask> removeOverlapping(Mask mask, List<Mask> removedList) {
        for (ItemGroup group : _itemGroupsByBitCount) {
            final Iterator<Mask> iter = group.items.iterator();
            Mask item;
            while (iter.hasNext()) {
                item = iter.next();
                if (mask.intersects(item)) {
                    iter.remove();
                    removedList.add(item);
                    size--;
                }
            }
        }
        return removedList;
    }

    /**
     * Checks whether the given mask intersects with all sieve items.
     * @param mask Mask to check against the Items.
     * @return True if the mask contains at least one bit intersecting with each sieve item.
     */
    public synchronized boolean doesMaskSatisfy(Mask mask) {
        for (ItemGroup group : _itemGroupsByBitCount) {
            for (Mask item : group.items) {
                if (!item.intersects(mask)) {
                    return false;
                }
            }
        }
        return true;
    }

    @Override
    public synchronized String toString() {
        StringBuilder strb = new StringBuilder();
        strb.append("{\n");

        for (ItemGroup group : _itemGroupsByBitCount) {
            if (group.items.size() > 0) {
                strb.append(String.format("  [%d]: [\n", group.order));
                for (Mask item : group.items) {
                    strb.append(String.format("    %s\n", _config.filter(item).toString()));
                }
                strb.append("  ],\n");
            }
        }

        strb.append("}");
        return strb.toString();
    }
}
