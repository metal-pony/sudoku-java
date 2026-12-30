package io.github.metal_pony.sudoku;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiPredicate;

import com.google.gson.JsonParseException;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;

import io.github.metal_pony.sudoku.SieveSearcher.Node.NodeJsonAdapter;

/**
 * Used to perform a hitting-set puzzle search using a sieve.
 */
public class SieveSearcher {
  public static class Node {
    Node prev;
    SudokuMask mask;
    SudokuMask seen;
    int[] choices;
    int index;
    Node(Node prev, SudokuMask mask, SudokuMask seen, SudokuMask choices) {
      this.prev = prev;
      this.mask = new SudokuMask(mask);
      this.seen = new SudokuMask(seen);
      this.choices = choices.toIndicesCached();
      this.index = this.choices.length;
      rotate();
    }
    int current() {
      return (this.index >= 0) ? this.choices[this.index] : -1;
    }
    // Rotates this node to its alternative choice.
    boolean rotate() {
      if (index < 0) return false;

      if (index < choices.length) {
        mask.unsetBit(choices[index]);
        seen.setBit(choices[index]);
      }
      do {
        index--;
      } while (index >= 0 && seen.testBit(choices[index]));
      if (index < 0) return false;

      mask.setBit(choices[index]);
      return true;
    }
    // Creates a new Node with choices extended from this one.
    Node next(SudokuSieve sieve) {
      if (index < 0) return null;
      SudokuMask item = sieve.firstNotOverlapping(mask);
      if (item == null) return null;
      return new Node(this, mask, seen, item);
    }
    public Map<String,Object> toMap() {
      return new HashMap<String, Object>(){{
        put("mask", mask.toStringDots());
        put("seen", seen.toStringDots());
        put("choices", choices);
        put("index", index);
        put("prev", prev == null ? "null" : prev.toMap());
      }};
    }

    public static class NodeJsonAdapter extends TypeAdapter<Node> {
      /** Error message displayed when encountering unexpected json.*/
      static final String UNEXPECTED_NAME = "Unexpected name in Node json: %s";

      @Override
      public void write(JsonWriter writer, Node n) throws IOException {
        writer.beginObject();
        if (n.prev != null) {
          writer.name("prev");
          write(writer, n.prev);
        }
        writer.name("mask").value(n.mask.toStringDots());
        writer.name("seen").value(n.seen.toStringDots());
        // writer.name("mask").value("0x" + n.mask.toBigInt().toString(16));
        // writer.name("seen").value("0x" + n.seen.toBigInt().toString(16));
        writer.name("index").value(n.index);
        writer.name("choices");
        writer.beginArray();
        for (int choice : n.choices) {
          writer.value(choice);
        }
        writer.endArray();
        writer.endObject();
      }

      @Override
      public Node read(JsonReader reader) throws IOException {
        if (reader.peek() == JsonToken.NULL) {
          reader.nextNull();
          return null;
        }

        Node node = new Node(null, new SudokuMask(), new SudokuMask(), new SudokuMask());
        reader.beginObject();
        while (reader.hasNext()) {
          String name = reader.nextName();
          switch (name) {
            case "prev":
              node.prev = read(reader);
              break;
            case "mask":
              node.mask = new SudokuMask(reader.nextString());
              break;
            case "seen":
              node.seen = new SudokuMask(reader.nextString());
              break;
            case "index":
              node.index = reader.nextInt();
              break;
            case "choices":
              List<Integer> choicesList = new ArrayList<>();
              reader.beginArray();
              while (reader.hasNext()) {
                choicesList.add(reader.nextInt());
              }
              reader.endArray();
              node.choices = new int[choicesList.size()];
              for (int i = 0; i < choicesList.size(); i++) {
                node.choices[i] = choicesList.get(i);
              }
              break;
            default:
              throw new JsonParseException(String.format(UNEXPECTED_NAME, name));
          }
        }
        reader.endObject();
        return node;
      }
    }
  }

  void printf(String format, Object... args) {
    System.out.printf(format, args);
  }
  void println(String str) {
    System.out.println(str);
  }

  public void search(Node rootNode) {
    if (rootNode == null) rootNode = getRootNodeFromMask(null);
    SudokuSieve sieve = group.getClone();
    Sudoku solution = sieve.config();
    // printf("Solution:\n%s\n", solution.toString());
    // printf("Sieve:\n{items: %d}\n", sieve.size());
    // Node root = new Node(null, baseMask, baseMask, rootItem);
    printf(
      "Search([%d] %s) { sieve: %d; totalSieveChks: %d; totalPuzzChks: %d }\n",
      rootNode.mask.bitCount(),
      solution.filterStr(rootNode.mask),
      sieve.size(),
      sieveChecks.get(),
      puzzleChecks.get()
    );

    Node node = rootNode;
    // long puzzles = 0L; // Number of puzzles found directly from running this search
    long _totalSC = 0L;
    long _totalPC = 0L;
    long _sc = 0L;
    long _pc = 0L;

    while (node != null && active) {
      SudokuMask mask = node.mask;

      // boolean sieveSatisfied = sieve.doesMaskSatisfy(mask);
      // boolean isPuzzle = sieveSatisfied && solution.filter(mask).solutionsFlag() == 1;

      _sc++;
      _totalSC++;
      if (sieve.doesMaskSatisfy(mask)) {
      // if (sieveSatisfied) {
        Sudoku maskedGrid = solution.filter(mask);
        int flag = maskedGrid.solutionsFlag();
        _pc++;
        _totalPC++;

        if (flag == 1) {
        // if (isPuzzle) {
          // puzzles++;
          // maxClues = mask.bitCount();
          synchronized (this) {
            maxClues = Math.min(maxClues, mask.bitCount());
          }
          sieveChecks.getAndAdd(_sc);
          _sc = 0L;
          puzzleChecks.getAndAdd(_pc);
          _pc = 0L;
          // System.out.printf("%d [%d] %s\n", puzzles, numBits, maskedGrid.toString());
          if (!callback.test(this, maskedGrid)) {
            active = false;
            break;
          }
        } else {
          int count = 0;
          for (Sudoku _solution : maskedGrid.solutions()) {
            if (sieve.add(solution.diffMask(_solution))) {
              break;
            }
            if (++count >= 8) break;
          }

          if (mask.bitCount() < maxClues) {
            Node extended = node.next(sieve);
            if (extended != null) {
              node = extended;
              continue;
            }
          }
        }
      } else {
        if (mask.bitCount() < maxClues) {
          Node next = node.next(sieve);
          if (next != null) {
            if (
              mask.bitCount() < breakoutThreshold
              && nodes.size() < queueMaxTarget
            ) {
              next.prev = null;
              nodes.offer(next);
              printf("🔸 qSize: %d; [%d] %s\n",
                nodes.size(),
                mask.bitCount(),
                solution.filterStr(next.mask)
              );
            } else {
              node = next;
              continue;
            }
          }
        }
      }

      while (node != null && !node.rotate()) {
        node = node.prev;
      }
    }

    if (node != null) {
      nodes.offer(node);
    }
    sieveChecks.getAndAdd(_sc);
    puzzleChecks.getAndAdd(_pc);
    printf("Search finished; added sieveChecks: %d; puzzleChecks: %d\n", _totalSC, _totalPC);
  }

  public void searchAsync(
    Node rootNode,
    int numThreads,
    int queueMaxTarget,
    int breakoutThreshold
  ) {
    println("Async Search Initializing...");
    Node root = (rootNode == null) ? getRootNodeFromMask(null) : rootNode;
    if (root == null) {
      throw new IllegalStateException("Could not create root node for search");
    }
    this.breakoutThreshold = breakoutThreshold;
    this.queueMaxTarget = queueMaxTarget;
    if (!nodes.offer(root)) {
      throw new IllegalStateException("Could not queue root node for search");
    }
    this.active = true;
    SudokuSieve sieve = group.getClone();
    Sudoku solution = sieve.config();
    printf("Solution:\n%s\n", solution.toString());
    printf("Sieve:\n{items: %d}\n", sieve.size());

    initPool(numThreads);
  }

  public void continueSearchAsync(
    int numThreads,
    int queueMaxTarget,
    int breakoutThreshold
  ) {
    println("Async Search Initializing...");
    if (nodes.isEmpty()) {
      println("🚨 Could not continue async search. Search queue is empty.");
      return;
    }
    this.breakoutThreshold = breakoutThreshold;
    this.queueMaxTarget = queueMaxTarget;
    this.active = true;
    SudokuSieve sieve = group.getClone();
    Sudoku solution = sieve.config();
    printf("Solution: %s\n", solution.toString());
    printf("Sieve: {items: %d}\n", sieve.size());
    printf("{ #nodes: %d; sieveChecks: %d; puzzleChecks: %d; maxClues: %d }\n",
      nodes.size(),
      sieveChecks.get(),
      puzzleChecks.get(),
      maxClues
    );
    initPool(numThreads);
  }

  SieveGroup group;
  int maxClues;
  AtomicLong sieveChecks;
  AtomicLong puzzleChecks;
  BlockingQueue<Node> nodes;
  volatile boolean active;
  private BiPredicate<SieveSearcher,Sudoku> callback;
  int breakoutThreshold = 12;
  int queueMaxTarget = 64;
  ThreadPoolExecutor pool;

  SieveSearcher(
    SudokuSieve sieve,
    int maxClues,
    BiPredicate<SieveSearcher,Sudoku> callback
  ) {
    this.group = new SieveGroup(sieve);
    this.maxClues = maxClues;
    this.sieveChecks = new AtomicLong();
    this.puzzleChecks = new AtomicLong();
    this.nodes = new LinkedBlockingQueue<>();
    this.active = true;
    this.callback = callback;
  }

  public void setCallback(BiPredicate<SieveSearcher,Sudoku> callback) {
    this.callback = callback;
  }

  public SudokuSieve getSieve() {
    return group.master;
  }

  private static class SieveGroup {
    SudokuSieve master;

    SieveGroup(SudokuSieve master) {
      this.master = master;
    }

    SudokuSieve getClone() {
      return new SudokuSieve(master) {
        @Override
        public synchronized boolean add(SudokuMask item) {
          boolean result = super.add(item);
          if (result) master.rawAdd(item);
          return result;
        }
      };
    }
  }

  private void initPool(int numThreads) {
    if (pool == null) {
      this.pool = new ThreadPoolExecutor(
        numThreads, numThreads,
        5L, TimeUnit.MINUTES,
        new ArrayBlockingQueue<>(numThreads * 4)
      );
      pool.prestartAllCoreThreads();
    }
    for (int n = 0; n < numThreads; n++) {
      executeWithErrorContext("Search worker", this::runWorker);
    }
  }

  private void runWorker() {
    while (active) {
      Node node;
      try {
        node = nodes.poll(100L, TimeUnit.MILLISECONDS);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return;
      }
      if (node != null) {
        search(node);
      }
    }
  }

  private void executeWithErrorContext(String taskDescription, Runnable task) {
    pool.execute(() -> {
      try {
        task.run();
      } catch (RuntimeException e) {
        System.err.printf("%s failed: %s%n", taskDescription, e);
        throw e;
      }
    });
  }

  public synchronized void pause() {
    this.active = false;
  }

  public void resume() {

  }

  public boolean waitForPoolToDrain() {
    if (pool == null) return true;
    try {
      pool.awaitTermination(1L, TimeUnit.HOURS);
      return true;
    } catch (InterruptedException e) {
      e.printStackTrace();
    }
    return false;
  }

  /**
   * Shuts down the Searcher's thread pool, blocking for up to 1 hour while
   * the threads finish their work.
   * @return True if the shutdown was graceful; otherwise false (thread interruption).
   */
  public boolean shutdown() {
    pause();
    pool.shutdown();
    return waitForPoolToDrain();
  }

  /**
   * Creates a Node to be used as the root of the search function,
   * @param mask
   * @return
   */
  public Node getRootNodeFromMask(SudokuMask mask) {
    SudokuSieve sieve = group.getClone();
    if (mask == null) mask = new SudokuMask();

    // First check that mask isn't a valid puzzle.
    Sudoku p = sieve.config().filter(mask);
    if (p.solutionsFlag() == 1) {
      System.out.println("🚨 Cannot create search root node because given mask is a valid puzzle!");
      return null;
    }

    SudokuMask rootItem = sieve.firstNotOverlapping(mask);
    int seedLevel = 2;
    while ((sieve.isEmpty() || rootItem == null)) {
      if (sieve.isEmpty()) {
        System.out.println("⚠️ Sieve source is empty!");
      } else {
        System.out.printf("⚠️ All sieve items overlap given mask {items: %d} !\n", sieve.size());
      }

      if (seedLevel >= 5) {
        System.out.println("🚨 Sieve cannot be seeded further.");
        return null;
      }

      System.out.printf("Seeding sieve, level %d... ", seedLevel);
      sieve.seed(seedLevel, Runtime.getRuntime().availableProcessors());
      System.out.printf("Done {items: %d}.\n", sieve.size());
      seedLevel++;
      rootItem = sieve.firstNotOverlapping(mask);
    }

    return new Node(null, mask, mask, rootItem);
  }

  public static class SieveSearcherTypeAdapter extends TypeAdapter<SieveSearcher> {
    /** Error message displayed when encountering unexpected json.*/
    static final String UNEXPECTED_NAME = "Unexpected name in Node json: %s";

    @Override
    public void write(JsonWriter writer, SieveSearcher searcher) throws IOException {
      SudokuSieveJsonAdapter sieveAdapter = new SudokuSieveJsonAdapter();
      NodeJsonAdapter nodeJsonAdapter = new NodeJsonAdapter();

      writer.beginObject();
      writer.name("sieve");
      sieveAdapter.write(writer, searcher.group.master);
      writer.name("maxClues").value(searcher.maxClues);
      writer.name("sieveChecks").value(searcher.sieveChecks);
      writer.name("puzzleChecks").value(searcher.puzzleChecks);
      writer.name("nodes");
      writer.beginArray();
      ArrayList<Node> _nodes = new ArrayList<>(searcher.nodes);
      _nodes.sort((n1, n2) -> {
        return Integer.compare(n2.mask.bitCount(), n1.mask.bitCount());
      });
      for (Node n : _nodes) {
        nodeJsonAdapter.write(writer, n);
      }
      writer.endArray();
      writer.endObject();
    }

    @Override
    public SieveSearcher read(JsonReader reader) throws IOException {
      if (reader.peek() == JsonToken.NULL) {
        reader.nextNull();
        return null;
      }

      SudokuSieveJsonAdapter sieveAdapter = new SudokuSieveJsonAdapter();
      NodeJsonAdapter nodeJsonAdapter = new NodeJsonAdapter();

      SieveSearcher searcher = new SieveSearcher(null, 81, null);
      reader.beginObject();
      while (reader.hasNext()) {
        String name = reader.nextName();
        switch (name) {
          case "sieve":
            searcher.group.master = sieveAdapter.read(reader);
            break;
          case "maxClues":
            searcher.maxClues = reader.nextInt();
            break;
          case "sieveChecks":
            searcher.sieveChecks.set(reader.nextLong());
            break;
          case "puzzleChecks":
            searcher.puzzleChecks.set(reader.nextLong());
            break;
          case "nodes":
            reader.beginArray();
            while (reader.hasNext()) {
              searcher.nodes.offer(nodeJsonAdapter.read(reader));
            }
            reader.endArray();
            break;
          default:
            throw new JsonParseException(String.format(UNEXPECTED_NAME, name));
        }
      }
      reader.endObject();
      return searcher;
    }
  }
}
