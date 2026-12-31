package io.github.metal_pony.sudoku;

/**
 * A Node is a basic structure containing a reference to a previous Node,
 * some data, and a generator method for creating next Nodes.
 * @param <T> Type of data Nodes will contain.
 */
public abstract class Node<T> {
    Node<T> prev;
    T data;

    /**
     * Creates a new Node with the given parent Node and data.
     * @param prev Parent Node.
     * @param data Data held by this Node.
     */
    Node(Node<T> prev, T data) {
        this.prev = prev;
        this.data = data;
    }

    /**
     * Gets the Node's data.
     * @return Nodes's data.
     */
    public T data() {
        return data;
    }

    /**
     * Gets the previous Node.
     * @return Previous Node.
     */
    public Node<T> prev() {
        return prev;
    }

    /**
     * Gets whether a next Node exists.
     * @return True if there is a next Node; otherwise false.
     */
    public abstract boolean hasNext();

    /**
     * Gets a next Node, if one exists.
     * @return The next Node; or null if none exist.
     */
    public abstract Node<T> next();
}
