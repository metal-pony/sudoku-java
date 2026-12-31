package io.github.metal_pony.sudoku;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.BiPredicate;

import com.google.gson.JsonParseException;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;

/**
 * Used to perform a hitting-set puzzle search using a sieve.
 */
public class SieveSearcher {
  Sieve sieve;
  private BiPredicate<SieveSearcher,Sudoku> callback;

  volatile int maxClues;
  volatile long sieveChecks;
  volatile long puzzleChecks;
  volatile boolean active;

  BlockingQueue<Node> nodes;
  int breakoutThreshold = 12;
  int queueMaxTarget = 64;
  ThreadPoolExecutor pool;

  /**
   * Creates a new Searcher for the given Sieve, targetting puzzles with at most maxClues,
   * and invoking callback (synchronously) when puzzles are found.
   * @param sieve Sieve
   * @param maxClues Max clues for puzzle search
   * @param callback Called when a puzzle is found
   */
  public SieveSearcher(
    Sieve sieve,
    int maxClues,
    BiPredicate<SieveSearcher,Sudoku> callback
  ) {
    this.sieve = sieve;
    this.callback = callback;
    this.maxClues = maxClues;
    this.sieveChecks = 0L;
    this.puzzleChecks = 0L;
    this.active = true;
    this.nodes = new LinkedBlockingQueue<>();
  }

  /**
   * Sets the callback function that is triggered when a puzzle is found.
   * The function should return true to continue the search, or false to terminate it.
   * @param callback Function called for each puzzle found.
   */
  public void setCallback(BiPredicate<SieveSearcher,Sudoku> callback) {
    this.callback = callback;
  }

  /**
   * Gets the Sieve associated with this searcher.
   * @return Sieve
   */
  public Sieve getSieve() {
    return sieve;
  }

  /**
   * Performs a search from the given Node
   * @param rootNode Root Node
   */
  public void search(Node rootNode) {
    if (rootNode == null) rootNode = getRootNodeFromMask(null);
    Sieve clone = this.sieve.getClone();
    Sudoku solution = clone.config();
    // printf("Solution:\n%s\n", solution.toString());
    // printf("Sieve:\n{items: %d}\n", sieve.size());
    // Node root = new Node(null, baseMask, baseMask, rootItem);
    printf(
      "Search([%d] %s) { sieve: %d; totalSieveChks: %d; totalPuzzChks: %d }\n",
      rootNode.mask.bitCount(),
      solution.filterStr(rootNode.mask),
      clone.size(),
      sieveChecks,
      puzzleChecks
    );

    Node node = rootNode;
    // long puzzles = 0L; // Number of puzzles found directly from running this search
    long _totalSC = 0L;
    long _totalPC = 0L;
    long _sc = 0L;
    long _pc = 0L;

    while (node != null && active) {
      Mask mask = node.mask;

      // boolean sieveSatisfied = sieve.doesMaskSatisfy(mask);
      // boolean isPuzzle = sieveSatisfied && solution.filter(mask).solutionsFlag() == 1;

      _sc++;
      _totalSC++;
      if (clone.doesMaskSatisfy(mask)) {
      // if (sieveSatisfied) {
        Sudoku maskedGrid = solution.filter(mask);
        int flag = maskedGrid.solutionsFlag();
        _pc++;
        _totalPC++;

        if (flag == 1) {
        // if (isPuzzle) {
          // puzzles++;
          // maxClues = mask.bitCount();
          maxClues = Math.min(maxClues, mask.bitCount());
          sieveChecks += _sc;
          _sc = 0L;
          puzzleChecks += _pc;
          _pc = 0L;
          // System.out.printf("%d [%d] %s\n", puzzles, numBits, maskedGrid.toString());
          synchronized (this) {
            if (!callback.test(this, maskedGrid)) {
              active = false;
              break;
            }
          }
        } else {
          int count = 0;
          for (Sudoku _solution : maskedGrid.solutions()) {
            Mask item = solution.diffMask(_solution);
            // if ((item.bitCount() > 0 && clone.add(item)) || ++count >= 8) break;
            // I think we can't use count to break, because the sieve may require more items to continue.
            // If maskedGrid is particularly sparse, then solutions may differ greatly,
            // and add will likely fail many times. We should ensure at least one item is added.
            if ((item.bitCount() > 0 && clone.add(item))) break;
          }

          if (mask.bitCount() < maxClues) {
            Node extended = node.next(clone);
            if (extended != null) {
              node = extended;
              continue;
            }
          }
        }
      } else {
        if (mask.bitCount() < maxClues) {
          Node next = node.next(clone);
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
    sieveChecks += _sc;
    puzzleChecks += _pc;
    printf("Search finished; added sieveChecks: %d; puzzleChecks: %d\n", _totalSC, _totalPC);
  }

  /**
   * Initiates an asynchronous search from the given Node.
   * @param rootNode Root Node to search from. If null,
   * @param numThreads Number of threads to use.
   * @param queueMaxTarget Target number of search head nodes held in the internal queue.
   * @param breakoutThreshold Number of clues in which a node cannot split into a separate search head
   */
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
    Sieve clone = this.sieve.getClone();
    Sudoku solution = clone.config();
    printf("Solution:\n%s\n", solution.toString());
    printf("Sieve:\n{items: %d}\n", clone.size());

    initPool(numThreads);
  }

  /**
   * Initiates an asynchronous search. Search head queue of Nodes is expected to already be populated.
   * @param numThreads Number of threads to use.
   * @param queueMaxTarget Target number of search head nodes held in the internal queue.
   * @param breakoutThreshold Number of clues in which a node cannot split into a separate search head
   */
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
    Sieve clone = this.sieve.getClone();
    Sudoku solution = clone.config();
    printf("Solution: %s\n", solution.toString());
    printf("Sieve: {items: %d}\n", clone.size());
    printf("{ #nodes: %d; sieveChecks: %d; puzzleChecks: %d; maxClues: %d }\n",
      nodes.size(),
      sieveChecks,
      puzzleChecks,
      maxClues
    );
    initPool(numThreads);
  }

  /**
   * Deactivates the search. Will cause internal threads to stop.
   */
  public synchronized void pause() {
    this.active = false;
  }

  /**
   * Resumes search with the given number of threads.
   * @param numThreads Number of threads to use.
   */
  public synchronized void resume(int numThreads) {
    this.active = true;
    initPool(numThreads);
  }

  /**
   * Blocks until the pool work is finished. Up to one hour.
   * Only call after pool shutdown.
   */
  private boolean waitForPoolToDrain() {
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
    boolean success = waitForPoolToDrain();
    pool = null;
    return success;
  }

  /**
   * Creates a Node to be used as the root of the search function,
   * @param mask Used as the seen mask for a root Node. If null, fallback is empty mask.
   * @return New Node to use as a search head, or null if a Node could not be generated.
   */
  public Node getRootNodeFromMask(Mask mask) {
    Sieve clone = this.sieve.getClone();
    if (mask == null) mask = new Mask();

    // First check that mask isn't a valid puzzle.
    Sudoku p = clone.config().filter(mask);
    if (p.solutionsFlag() == 1) {
      System.out.println("🚨 Cannot create search root node because given mask is a valid puzzle!");
      return null;
    }

    Mask rootItem = clone.firstNotOverlapping(mask);
    int seedLevel = 2;
    while ((clone.isEmpty() || rootItem == null)) {
      if (clone.isEmpty()) {
        System.out.println("⚠️ Sieve source is empty!");
      } else {
        System.out.printf("⚠️ All sieve items overlap given mask {items: %d} !\n", clone.size());
      }

      if (seedLevel >= 5) {
        System.out.println("🚨 Sieve cannot be seeded further.");
        return null;
      }

      System.out.printf("Seeding sieve, level %d... ", seedLevel);
      clone.seed(seedLevel, Runtime.getRuntime().availableProcessors());
      System.out.printf("Done {items: %d}.\n", clone.size());
      seedLevel++;
      rootItem = clone.firstNotOverlapping(mask);
    }

    return new Node(null, mask, mask, rootItem);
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

  /**
   * SieveSearcherTypeAdapter
   */
  public static class SieveSearcherTypeAdapter extends TypeAdapter<SieveSearcher> {
    /** Error message displayed when encountering unexpected json.*/
    static final String UNEXPECTED_NAME = "Unexpected name in Node json: %s";

    /**
     * Creates a new SieveSearcherTypeAdapter.
     */
    public SieveSearcherTypeAdapter() {
        super();
    }

    @Override
    public void write(JsonWriter writer, SieveSearcher searcher) throws IOException {
      SieveJsonAdapter sieveAdapter = new SieveJsonAdapter();
      NodeJsonAdapter nodeJsonAdapter = new NodeJsonAdapter();

      writer.beginObject();
      writer.name("sieve");
      sieveAdapter.write(writer, searcher.sieve);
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

      SieveJsonAdapter sieveAdapter = new SieveJsonAdapter();
      NodeJsonAdapter nodeJsonAdapter = new NodeJsonAdapter();

      SieveSearcher searcher = new SieveSearcher(null, 81, null);
      reader.beginObject();
      while (reader.hasNext()) {
        String name = reader.nextName();
        switch (name) {
          case "sieve":
            searcher.sieve = sieveAdapter.read(reader);
            break;
          case "maxClues":
            searcher.maxClues = reader.nextInt();
            break;
          case "sieveChecks":
            searcher.sieveChecks = reader.nextLong();
            break;
          case "puzzleChecks":
            searcher.puzzleChecks = reader.nextLong();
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

  /**
   * Node
   */
  public static class Node {
    Node prev;
    Mask mask;
    Mask seen;
    int[] choices;
    int index;
    Node(Node prev, Mask mask, Mask seen, Mask choices) {
      this.prev = prev;
      this.mask = new Mask(mask);
      this.seen = new Mask(seen);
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
    Node next(Sieve sieve) {
      if (index < 0) return null;
      Mask item = sieve.firstNotOverlapping(mask);
      if (item == null) return null;
      return new Node(this, mask, seen, item);
    }
  }

  /**
   * NodeJsonAdapter
   */
  public static class NodeJsonAdapter extends TypeAdapter<Node> {
    /** Error message displayed when encountering unexpected json.*/
    static final String UNEXPECTED_NAME = "Unexpected name in Node json: %s";

    /**
     * Creates a new NodeJsonAdapter.
     */
    public NodeJsonAdapter() {
        super();
    }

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

      Node node = new Node(null, new Mask(), new Mask(), new Mask());
      reader.beginObject();
      while (reader.hasNext()) {
        String name = reader.nextName();
        switch (name) {
          case "prev":
            node.prev = read(reader);
            break;
          case "mask":
            node.mask = new Mask(reader.nextString());
            break;
          case "seen":
            node.seen = new Mask(reader.nextString());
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

  private static void printf(String format, Object... args) {
    System.out.printf(format, args);
  }
  private static void println(String str) {
    System.out.println(str);
  }
}
