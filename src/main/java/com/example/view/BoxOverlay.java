package com.example.view;

import javafx.geometry.BoundingBox;
import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.scene.Cursor;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.ContextMenu;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.shape.Line;
import javafx.scene.transform.Rotate;

public abstract class BoxOverlay extends Group implements Layerable {
    private static final double ROTATE_HANDLE_OFFSET = 30;
    private static final double ROTATE_SNAP_DEGREES = 15;
    private static final Cursor[] RESIZE_CURSORS = { Cursor.E_RESIZE, Cursor.SE_RESIZE, Cursor.S_RESIZE,
            Cursor.SW_RESIZE };
    private static final MenuSlot MENU = new MenuSlot();

    protected final Node content;
    private final double minSize;
    private final Region resizeHandle = Handles.sizedSquare(Cursor.SE_RESIZE);
    private final Region rotateHandle = Handles.round(Handles.GREEN, Cursor.HAND);
    private final Line rotateLine = new Line();
    private final Group handles = new Group(rotateLine, resizeHandle, rotateHandle);
    private final Rotate spin = new Rotate();
    private final MoveDrag move = new MoveDrag(this, () -> this.snap);
    private SnapGuides snap;
    private Runnable onDelete;

    private double width, height;
    private Point2D fixedCorner;
    private double rotation;
    private boolean selected, resizing, rotating, handleSuppressed;
    private double resizeStartX, resizeStartY, resizeStartWidth, resizeStartHeight;

    protected BoxOverlay(Node content, double x, double y, double width, double height, double minSize) {
        this.content = content;
        this.minSize = minSize;

        rotateLine.setStroke(Color.web(Handles.GREEN));
        rotateLine.setMouseTransparent(true);
        rotateLine.setVisible(false);

        content.getTransforms().add(spin);
        handles.getTransforms().add(spin);
        getChildren().addAll(content, handles);
        setLayoutX(x);
        setLayoutY(y);
        setSize(width, height);

        setCursor(Cursor.MOVE);
        setFocusTraversable(true);
        installMoveHandlers();
        installResizeHandlers();
        installRotateHandlers();

        Overlays.onOutsidePress(this, () -> {
            if (selected)
                setSelected(false);
        });
        Overlays.deleteOnKey(this, e -> onDelete != null, this::delete);
        setOnContextMenuRequested(e -> {
            setSelected(true);
            requestFocus();
            MENU.show(createMenu(), this, e);
            e.consume();
        });
    }

    protected abstract void resizeContent(double width, double height);

    protected abstract ContextMenu createMenu();

    protected final void setSize(double w, double h) {
        width = w;
        height = h;
        resizeContent(w, h);
        spin.setPivotX(w / 2);
        spin.setPivotY(h / 2);
        resizeHandle.setLayoutX(w - Handles.SIZE / 2);
        resizeHandle.setLayoutY(h - Handles.SIZE / 2);
        double cx = w / 2;
        rotateHandle.setLayoutX(cx - Handles.SIZE / 2);
        rotateHandle.setLayoutY(-ROTATE_HANDLE_OFFSET - Handles.SIZE / 2);
        rotateLine.setStartX(cx);
        rotateLine.setStartY(0);
        rotateLine.setEndX(cx);
        rotateLine.setEndY(-ROTATE_HANDLE_OFFSET);
    }

    final Bounds rotatedBounds() {
        return spin.transform(new BoundingBox(0, 0, width, height));
    }

    protected final double width() {
        return width;
    }

    protected final double height() {
        return height;
    }

    public void setRotation(double degrees) {
        rotation = ((degrees % 360) + 360) % 360;
        spin.setAngle(rotation);
        resizeHandle.setCursor(RESIZE_CURSORS[(int) Math.round((rotation + 45) / 45) % 4]);
    }

    protected final double rotation() {
        return rotation;
    }

    @Override
    public void setSelected(boolean value) {
        selected = value;
        updateHandleVisibility();
    }

    public boolean isSelected() {
        return selected;
    }

    @Override
    public void setHandleSuppressed(boolean suppressed) {
        handleSuppressed = suppressed;
        updateHandleVisibility();
    }

    public void setSnap(SnapGuides snap) {
        this.snap = snap;
    }

    public void setOnDelete(Runnable r) {
        onDelete = r;
    }

    public void delete() {
        if (onDelete != null)
            onDelete.run();
    }

    private void updateHandleVisibility() {
        boolean show = !handleSuppressed && (selected || resizing || rotating);
        Motion.fadeVisible(resizeHandle, show, handleSuppressed);
        Motion.fadeVisible(rotateHandle, show, handleSuppressed);
        Motion.fadeVisible(rotateLine, show, handleSuppressed);
    }

    private void installMoveHandlers() {
        content.setOnMousePressed(e -> {
            setSelected(true);
            requestFocus();
            if (e.isPrimaryButtonDown())
                move.begin(e);
            e.consume();
        });
        content.setOnMouseDragged(e -> {
            if (e.isPrimaryButtonDown())
                move.update(e);
            e.consume();
        });
    }

    private void installResizeHandlers() {
        resizeHandle.setOnMousePressed(e -> {
            Point2D p = getParent().sceneToLocal(e.getSceneX(), e.getSceneY());
            resizeStartX = p.getX();
            resizeStartY = p.getY();
            fixedCorner = spin.transform(0, 0).add(getLayoutX(), getLayoutY());
            resizeStartWidth = width;
            resizeStartHeight = height;
            resizing = true;
            e.consume();
        });
        resizeHandle.setOnMouseDragged(e -> {
            Point2D p = getParent().sceneToLocal(e.getSceneX(), e.getSceneY());
            Point2D d = new Rotate(-rotation).transform(p.getX() - resizeStartX, p.getY() - resizeStartY);
            double dx = d.getX();
            double dy = d.getY();
            if (e.isControlDown())
                resizeProportionally(dx, dy);
            else
                resizeFreely(dx, dy, e);
            Point2D corner = spin.transform(0, 0);
            setLayoutX(fixedCorner.getX() - corner.getX());
            setLayoutY(fixedCorner.getY() - corner.getY());
            e.consume();
        });
        resizeHandle.setOnMouseReleased(e -> endGesture(e));
    }

    private void resizeProportionally(double dx, double dy) {
        if (snap != null)
            snap.clear();
        double scale = Math.max((resizeStartWidth + dx) / resizeStartWidth,
                (resizeStartHeight + dy) / resizeStartHeight);
        scale = Math.max(scale, Math.max(minSize / resizeStartWidth, minSize / resizeStartHeight));
        setSize(resizeStartWidth * scale, resizeStartHeight * scale);
    }

    private void resizeFreely(double dx, double dy, MouseEvent e) {
        double w = Math.max(minSize, resizeStartWidth + dx);
        double h = Math.max(minSize, resizeStartHeight + dy);
        if (snap != null && rotation == 0) {
            double[] s = snap.resize(this, w, h, true, true, e.isAltDown());
            w = Math.max(minSize, s[0]);
            h = Math.max(minSize, s[1]);
        }
        setSize(w, h);
    }

    private void installRotateHandlers() {
        rotateHandle.setOnMousePressed(e -> {
            rotating = true;
            updateHandleVisibility();
            e.consume();
        });
        rotateHandle.setOnMouseDragged(e -> {
            Point2D center = localToScene(width / 2, height / 2);
            double angle = Math.toDegrees(Math.atan2(e.getSceneX() - center.getX(), -(e.getSceneY() - center.getY())));
            if (e.isControlDown())
                angle = Math.round(angle / ROTATE_SNAP_DEGREES) * ROTATE_SNAP_DEGREES;
            setRotation(angle);
            e.consume();
        });
        rotateHandle.setOnMouseReleased(e -> endGesture(e));
    }

    private void endGesture(MouseEvent e) {
        resizing = false;
        rotating = false;
        updateHandleVisibility();
        e.consume();
    }
}
