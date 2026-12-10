package ru.sut.filesystem;

import javax.swing.event.TreeModelListener;
import javax.swing.tree.TreeModel;
import javax.swing.tree.TreePath;

final class TreeEntries implements TreeModel {
    private final Entry root;
    TreeEntries(Entry root) { this.root = root; }
    @Override public Entry getRoot() { return root; }
    @Override public Object getChild(Object parent, int index) { return ((Entry) parent).children.get(index); }
    @Override public int getChildCount(Object parent) { return ((Entry) parent).children.size(); }
    @Override public boolean isLeaf(Object node) { return getChildCount(node) == 0; }
    @Override public int getIndexOfChild(Object parent, Object child) { return ((Entry) parent).children.indexOf(child); }
    @Override public void valueForPathChanged(TreePath path, Object value) {}
    @Override public void addTreeModelListener(TreeModelListener listener) {}
    @Override public void removeTreeModelListener(TreeModelListener listener) {}
}
