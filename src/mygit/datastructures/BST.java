package mygit.datastructures;

public class BST<K extends Comparable<K>, V> {
    private static class Node<K, V> {
        K key;
        V value;
        Node<K, V> left;
        Node<K, V> right;

        Node(K key, V value) {
            this.key = key;
            this.value = value;
        }
    }

    private Node<K, V> root;
    private int size;

    public BST() {
        this.root = null;
        this.size = 0;
    }

    public void insert(K key, V value) {
        if (key == null) return;
        if (root == null) {
            root = new Node<>(key, value);
            size++;
            return;
        }
        Node<K, V> current = root;
        while (true) {
            int cmp = key.compareTo(current.key);
            if (cmp == 0) {
                current.value = value;
                return;
            } else if (cmp < 0) {
                if (current.left == null) {
                    current.left = new Node<>(key, value);
                    size++;
                    return;
                }
                current = current.left;
            } else {
                if (current.right == null) {
                    current.right = new Node<>(key, value);
                    size++;
                    return;
                }
                current = current.right;
            }
        }
    }

    public V get(K key) {
        Node<K, V> node = findNode(key);
        return node == null ? null : node.value;
    }

    public boolean contains(K key) {
        return findNode(key) != null;
    }

    private Node<K, V> findNode(K key) {
        if (key == null) return null;
        Node<K, V> current = root;
        while (current != null) {
            int cmp = key.compareTo(current.key);
            if (cmp == 0) return current;
            current = (cmp < 0) ? current.left : current.right;
        }
        return null;
    }

    public boolean remove(K key) {
        if (key == null || !contains(key)) return false;
        root = removeRec(root, key);
        size--;
        return true;
    }

    private Node<K, V> removeRec(Node<K, V> node, K key) {
        if (node == null) return null;
        int cmp = key.compareTo(node.key);
        if (cmp < 0) {
            node.left = removeRec(node.left, key);
        } else if (cmp > 0) {
            node.right = removeRec(node.right, key);
        } else {
            if (node.left == null) return node.right;
            if (node.right == null) return node.left;
            Node<K, V> minNode = findMin(node.right);
            node.key = minNode.key;
            node.value = minNode.value;
            node.right = removeRec(node.right, minNode.key);
        }
        return node;
    }

    private Node<K, V> findMin(Node<K, V> node) {
        while (node.left != null) {
            node = node.left;
        }
        return node;
    }

    public MyArrayList<V> inOrderValues() {
        MyArrayList<V> result = new MyArrayList<>();
        inOrderValuesRec(root, result);
        return result;
    }

    private void inOrderValuesRec(Node<K, V> node, MyArrayList<V> result) {
        if (node == null) return;
        inOrderValuesRec(node.left, result);
        result.add(node.value);
        inOrderValuesRec(node.right, result);
    }

    public MyArrayList<K> inOrderKeys() {
        MyArrayList<K> result = new MyArrayList<>();
        inOrderKeysRec(root, result);
        return result;
    }

    private void inOrderKeysRec(Node<K, V> node, MyArrayList<K> result) {
        if (node == null) return;
        inOrderKeysRec(node.left, result);
        result.add(node.key);
        inOrderKeysRec(node.right, result);
    }

    public int size() {
        return size;
    }

    public boolean isEmpty() {
        return size == 0;
    }

    public void clear() {
        root = null;
        size = 0;
    }
}