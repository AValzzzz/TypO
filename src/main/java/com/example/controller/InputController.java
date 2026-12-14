package com.example.controller;

import java.io.IOException;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.UnaryOperator;

import com.example.model.CodeBlockStyler;
import com.example.model.LinkHandler;
import com.example.model.Page;
import com.example.model.ParagraphStyle;
import com.example.model.ParagraphStyle.ListKind;
import com.example.model.TextStyle;
import com.example.model.actions.DeletePage;
import com.example.model.actions.Help;
import com.example.model.actions.ImportImage;
import com.example.model.actions.InsertArrow;
import com.example.model.actions.InsertShape;
import com.example.model.actions.InsertTable;
import com.example.model.actions.NewPage;
import com.example.model.actions.OpenFile;
import com.example.model.actions.Print;
import com.example.model.actions.Save;
import com.example.model.actions.SaveAs;
import com.example.model.actions.Settings;
import com.example.model.actions.ToggleOrientation;
import com.example.model.i18n.I18n;
import com.example.model.io.DocumentSession;
import com.example.model.io.DocxDocumentWriter;
import com.example.model.io.PageContent;
import com.example.model.io.PageContent.FloatingContent;
import com.example.model.language.BackslashInputHandler;
import com.example.model.language.CommandRegistry;
import com.example.model.language.TocCommand;
import com.example.model.language.maths.MathCommands;
import com.example.model.language.shapes.ArrowCommand;
import com.example.model.language.shapes.ShapeCommand;
import com.example.model.language.tables.TableCommand;
import com.example.model.settings.AppSettings;
import com.example.model.settings.HeaderFooter;
import com.example.model.settings.Margins;
import com.example.view.CodeOutputOverlay;
import com.example.view.CodeRunController;
import com.example.view.Icons;
import com.example.view.Layerable;
import com.example.view.Motion;
import com.example.view.Nodes;
import com.example.view.RichTextArea;
import com.example.view.SmoothCaret;
import com.example.view.SmoothViewport;
import com.example.view.TextFormatMenu;
import com.example.view.TextSelectionMover;
import com.example.view.Toast;

import javafx.application.Platform;
import javafx.beans.property.DoubleProperty;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar.ButtonData;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollBar;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.AnchorPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.stage.Window;

public class InputController {
    @FXML
    private StackPane stackPane;

    @FXML
    private VBox pagesContainer;

    @FXML
    private Pane whitePane;

    @FXML
    private RichTextArea textEditor;

    @FXML
    private ScrollBar hScrollBar;

    @FXML
    private ScrollBar vScrollBar;

    @FXML
    private AnchorPane rootPane;

    private SmoothViewport viewport;

    private final List<Page> pages = new ArrayList<>();
    private ContextMenu activeMenu;
    private final Map<KeyCombination, Runnable> shortcuts = createShortcuts();
    private Margins appliedMargins = AppSettings.getInstance().getMargins();
    private final CommandRegistry commandRegistry = new CommandRegistry();
    private final DocumentSession session = new DocumentSession();
    private FloatingShortcuts floatingShortcuts;
    private final UnsavedChanges unsavedChanges = new UnsavedChanges(pages, session, this::handleSave, () -> recovery().forget());
    private final Recovery recovery = new Recovery(pages, session);
    private FindReplace findReplace;
    private final ListUpdater lists = ListUpdater.ofPages(() -> pages);
    private final PageFlow flow = new PageFlow(pages, new PageFlow.Host() {
        @Override
        public Page insertPageAfter(Page page) {
            return createPageAfter(page);
        }

        @Override
        public void insertPage(Page page, int index) {
            pagesContainer.getChildren().add(index, page.getPane());
            pages.add(index, page);
            numberPages();
        }

        @Override
        public void textChanged(int position, int removed, int inserted) {
            codeRunner.textChanged(position, removed, inserted);
            findReplace.documentChanged();
            lists.schedule();
            toc.schedule();
        }

        @Override
        public void removePage(Page page) {
            pagesContainer.getChildren().remove(page.getPane());
            pages.remove(page);
            numberPages();
        }

        @Override
        public void layout(Page page) {
            page.getPane().applyCss();
            pagesContainer.layout();
        }

        @Override
        public void pagesChanged() {
            clampTranslate();
            codeRunner.scheduleReposition();
            findReplace.documentChanged();
        }

        @Override
        public void caretMoved(RichTextArea editor) {
            Platform.runLater(() -> scrollCaretIntoView(editor));
        }

        @Override
        public void settled() {
            lists.updateNow();
            headerFooter.showEverywhere();
            toc.updateNow();
            findReplace.documentChanged();
            spelling.documentChanged();
            if (!flow.isBusy())
                unsavedChanges.settled();
        }
    });

    private final Spelling spelling = new Spelling(pages, flow);

    private final CodeRunController codeRunner = new CodeRunController(new CodeRunController.Document() {
        @Override
        public List<Page> chainOf(Page page) {
            return flow.chainOf(page);
        }

        @Override
        public int positionOf(Page page, int offset) {
            return flow.positionOf(page, offset);
        }

        @Override
        public Page pageAt(int position) {
            return flow.pageShowing(position);
        }
    });

    private final TocUpdater toc = new TocUpdater(pages, flow);
    private final HeaderFooterEditor headerFooter = new HeaderFooterEditor(pages, this::setupCell,
            unsavedChanges::schedule, page -> flow.schedule(page));

    @FXML
    public void initialize() {
        MathCommands.registerAll(commandRegistry);
        commandRegistry.register(new ShapeCommand());
        commandRegistry.register(new ArrowCommand());
        commandRegistry.register(new TableCommand());
        commandRegistry.register(new TocCommand());

        rootPane.setStyle("");
        rootPane.getStyleClass().add("app-root");

        viewport = new SmoothViewport(stackPane, pagesContainer, hScrollBar, vScrollBar);
        viewport.install();

        floatingShortcuts = new FloatingShortcuts(pages, this::setupCell, flow::undo, flow::redo);
        findReplace = new FindReplace(pages, flow, floatingShortcuts, this::scrollIntoView);
        findReplace.bar().install(rootPane);
        Page firstPage = new Page(whitePane, textEditor);
        setupPage(firstPage, 0);

        AppSettings st = AppSettings.getInstance();
        for (DoubleProperty p : List.of(st.marginLeftProperty(), st.marginTopProperty(),
                st.marginRightProperty(), st.marginBottomProperty()))
            p.addListener((obs, o, n) -> applyMarginsToAllPages());

        stackPane.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
            if (activeMenu != null && activeMenu.isShowing())
                activeMenu.hide();
        });

        rootPane.sceneProperty().addListener((obs, oldScene, scene) -> {
            if (scene != null) {
                DeadKeys.install(scene);
                floatingShortcuts.install(scene);
                spelling.install(scene);
                new FloatingPageDrag(pages, this::setupCell).install(scene);
                scene.addEventFilter(KeyEvent.KEY_PRESSED, this::onShortcut);
                scene.addEventFilter(MouseEvent.MOUSE_RELEASED, e -> findReplace.documentChanged());
            }
        });

        setupToolbar();
        Toast.install(rootPane);
    }

    public void install(Stage stage) {
        unsavedChanges.install(stage);
        recovery.start();
        stage.setOnHidden(e -> recovery.close());
        pages.get(0).getEditor().requestFocus();
    }

    private Recovery recovery() {
        return recovery;
    }

    private Map<KeyCombination, Runnable> createShortcuts() {
        Map<KeyCombination, Runnable> keys = new LinkedHashMap<>();
        keys.put(shortcut(KeyCode.S), this::handleSave);
        keys.put(shortcut(KeyCode.S, KeyCombination.SHIFT_DOWN), this::handleSaveAs);
        keys.put(shortcut(KeyCode.N), this::handleNew);
        keys.put(shortcut(KeyCode.O), this::handleOpenFile);
        keys.put(shortcut(KeyCode.P), this::print);
        keys.put(shortcut(KeyCode.F), () -> findReplace.open(rootPane.getScene().getFocusOwner(), false));
        keys.put(shortcut(KeyCode.H), () -> findReplace.open(rootPane.getScene().getFocusOwner(), true));
        keys.put(shortcut(KeyCode.B), () -> toggle(TextStyle::bold, TextStyle::withBold));
        keys.put(shortcut(KeyCode.I), () -> toggle(TextStyle::italic, TextStyle::withItalic));
        keys.put(shortcut(KeyCode.U), () -> toggle(TextStyle::underline, TextStyle::withUnderline));
        keys.put(shortcut(KeyCode.L), () -> toggleList(ListKind.BULLET));
        keys.put(shortcut(KeyCode.L, KeyCombination.SHIFT_DOWN), () -> toggleList(ListKind.NUMBER));
        return keys;
    }

    private static KeyCombination shortcut(KeyCode key, KeyCombination.Modifier... more) {
        List<KeyCombination.Modifier> modifiers = new ArrayList<>(List.of(more));
        modifiers.add(KeyCombination.SHORTCUT_DOWN);
        return new KeyCodeCombination(key, modifiers.toArray(KeyCombination.Modifier[]::new));
    }

    private static int headingKey(KeyEvent e) {
        if (!e.isShortcutDown() || e.isShiftDown() || e.isAltDown())
            return 0;
        return switch (e.getCode()) {
            case DIGIT1, NUMPAD1 -> 1;
            case DIGIT2, NUMPAD2 -> 2;
            case DIGIT3, NUMPAD3 -> 3;
            default -> switch (e.getText()) {
                case "1", "&" -> 1;
                case "2", "é" -> 2;
                case "3", "\"" -> 3;
                default -> 0;
            };
        };
    }

    private void toggleList(ListKind kind) {
        if (!(rootPane.getScene().getFocusOwner() instanceof RichTextArea area))
            return;
        boolean on = area.selectedParagraphStyles().stream().allMatch(s -> s.list() == kind);
        UnaryOperator<ParagraphStyle> change = s -> s.withList(on ? null : kind, s.level(), 0);
        Page page = flow.focusedPage();
        if (page != null)
            flow.styleParagraphs(page, change);
        else
            area.updateSelectionParagraphStyle(change);
    }

    private void onShortcut(KeyEvent e) {
        int heading = headingKey(e);
        Page page = heading > 0 ? flow.focusedPage() : null;
        if (page != null) {
            boolean on = page.getEditor().selectedParagraphStyles().stream().allMatch(s -> s.heading() == heading);
            flow.setHeading(page, on ? 0 : heading);
            e.consume();
            return;
        }
        for (Map.Entry<KeyCombination, Runnable> s : shortcuts.entrySet())
            if (s.getKey().match(e)) {
                e.consume();
                s.getValue().run();
                return;
            }
    }

    private void toggle(Function<TextStyle, Boolean> property, BiFunction<TextStyle, Boolean, TextStyle> change) {
        if (!(rootPane.getScene().getFocusOwner() instanceof RichTextArea area))
            return;
        Page page = pages.stream().filter(p -> p.getEditor() == area).findFirst().orElse(null);
        boolean on = page != null ? flow.all(page, property) : area.commonValue(property).orElse(false);
        UnaryOperator<TextStyle> toggled = s -> change.apply(s, !on);
        if (page != null)
            flow.format(page, toggled);
        else
            area.updateSelectionStyle(toggled);
    }

    private void print() {
        Path file = session.getCurrentFile();
        new Print(pages, stackPane.getScene().getWindow(), file == null ? "TypO" : file.getFileName().toString())
                .execute();
    }

    public void offerRecovery() {
        for (Recovery.Found found : Recovery.find()) {
            ButtonType recover = new ButtonType(I18n.t("recovery.recover"), ButtonData.YES);
            ButtonType delete = new ButtonType(I18n.t("recovery.delete"), ButtonData.NO);
            ButtonType later = new ButtonType(I18n.t("recovery.later"), ButtonData.CANCEL_CLOSE);
            String name = found.original() == null ? I18n.t("recovery.untitled")
                    : found.original().getFileName().toString();
            String time = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                    .format(found.time().atZone(ZoneId.systemDefault()));
            Alert alert = new Alert(Alert.AlertType.CONFIRMATION, I18n.t("recovery.content", name, time), recover,
                    delete, later);
            alert.setTitle(I18n.t("recovery.title"));
            alert.setHeaderText(I18n.t("recovery.header"));
            alert.initOwner(stackPane.getScene().getWindow());
            ButtonType choice = alert.showAndWait().orElse(later);
            if (choice == delete) {
                Recovery.delete(found);
            } else if (choice == recover) {
                recover(found);
                return;
            }
        }
    }

    private void recover(Recovery.Found found) {
        try {
            List<PageContent> content = new DocxDocumentWriter().read(recovery.adopt(found));
            loadDocument(content, found.original());
            session.setLosses(found.losses());
            unsavedChanges.recovered();
        } catch (IOException e) {
            new Alert(Alert.AlertType.ERROR, I18n.t("file.error.open", e.getMessage())).showAndWait();
        }
    }

    private void setupToolbar() {
        if (!(rootPane.lookup("#helpButton") instanceof Node help) || !(help.getParent() instanceof Pane bar))
            return;
        bar.getStyleClass().add("toolbar");
        viewport.setToolbar(bar);

        Icons.decorate(rootPane, "#newButton", Icons.NEW);
        Icons.decorate(rootPane, "#openButton", Icons.OPEN);
        Icons.decorate(rootPane, "#saveButton", Icons.SAVE);
        Icons.decorate(rootPane, "#saveAsButton", Icons.SAVE_AS);
        Icons.decorate(rootPane, "#newPageButton", Icons.NEW_PAGE);
        Icons.decorate(rootPane, "#helpButton", Icons.HELP);
        Icons.decorate(rootPane, "#settingsButton", Icons.SETTINGS);

        for (Node b : bar.getChildren())
            Motion.interactive(b);
        Motion.stagger(bar.getChildren(), 45);
    }

    private void attachContextMenu(Page page) {
        ContextMenu pageMenu = new ContextMenu();
        pageMenu.setAutoHide(true);

        MenuItem toggleOrientationItem = new MenuItem(I18n.t("page.toggleOrientation"));
        toggleOrientationItem.setOnAction(e -> {
            new ToggleOrientation(page).execute();
            flow.schedule(page);
        });

        MenuItem deletePageItem = new MenuItem(I18n.t("page.delete"));
        deletePageItem.setOnAction(e -> new DeletePage(page, () -> {
            flow.deletePage(page);
            floatingShortcuts.textEdited();
        }).execute());

        MenuItem importImageItem = new MenuItem(I18n.t("page.importImage"));
        importImageItem.setOnAction(e -> {
            Window owner = page.getPane().getScene().getWindow();
            new ImportImage(page, owner).execute();
        });

        MenuItem tocItem = new MenuItem(I18n.t("toc.insert"));
        tocItem.setOnAction(e -> toc.insert(page.getEditor()));

        MenuItem headerItem = new MenuItem(I18n.t("margin.header"));
        headerItem.setOnAction(e -> headerFooter.edit(page, true));
        MenuItem footerItem = new MenuItem(I18n.t("margin.footer"));
        footerItem.setOnAction(e -> headerFooter.edit(page, false));
        Menu marginMenu = new Menu(I18n.t("margin.menu"), null, headerItem, footerItem);

        page.getPane().addEventFilter(ContextMenuEvent.CONTEXT_MENU_REQUESTED, event -> {
            if (isInsideOverlay(event.getTarget()) || HeaderFooterEditor.contains(page, event.getTarget()))
                return;
            ContextMenu menu;
            if (flow.hasSelection(page)) {
                menu = createTextMenu(page);
            } else {
                flow.focusAt(page, event.getScreenX(), event.getScreenY());
                deletePageItem.setDisable(pages.size() < 2);
                pageMenu.getItems().setAll(toggleOrientationItem, deletePageItem, importImageItem, tocItem, marginMenu,
                        new SeparatorMenuItem(), TextFormatMenu.submenu(pageMenu, page.getEditor(),
                                change -> flow.format(page, change), change -> flow.styleParagraphs(page, change),
                                heading -> flow.setHeading(page, heading)));
                menu = pageMenu;
            }
            menu.getItems().addAll(codeRunner.contextItems(page, event.getScreenX(), event.getScreenY()));
            showMenu(menu, page, event);
            event.consume();
        });
    }

    private static boolean isInsideOverlay(Object target) {
        return Nodes.ancestor(target, Layerable.class) != null
                || Nodes.ancestor(target, CodeOutputOverlay.class) != null;
    }

    private ContextMenu createTextMenu(Page page) {
        return new TextFormatMenu(page.getEditor(),
                change -> flow.format(page, change),
                change -> flow.styleParagraphs(page, change),
                heading -> flow.setHeading(page, heading));
    }

    private void showMenu(ContextMenu menu, Page page, ContextMenuEvent event) {
        if (activeMenu != null && activeMenu.isShowing())
            activeMenu.hide();

        activeMenu = menu;
        menu.show(page.getPane(), event.getScreenX(), event.getScreenY());
    }

    private void clampTranslate() {
        viewport.refresh();
    }

    @FXML
    private void handleSave() {
        new Save(pages, stackPane.getScene().getWindow(), session).execute();
        unsavedChanges.refresh();
    }

    @FXML
    private void handleSaveAs() {
        new SaveAs(pages, stackPane.getScene().getWindow(), session).execute();
        unsavedChanges.refresh();
    }

    @FXML
    private void handleNew() {
        if (!unsavedChanges.confirmDiscard())
            return;
        AppSettings.getInstance().useDefaults();
        HeaderFooter.getInstance().set(HeaderFooter.Content.EMPTY);
        loadDocument(List.of(new PageContent(false)), null);
    }

    @FXML
    private void handleOpenFile() {
        if (!unsavedChanges.confirmDiscard())
            return;
        new OpenFile(stackPane.getScene().getWindow(), session, this::loadDocument).execute();
    }

    public void openFile(Path file) {
        if (!unsavedChanges.confirmDiscard())
            return;
        new OpenFile(stackPane.getScene().getWindow(), session, this::loadDocument).open(file);
    }

    private void loadDocument(List<PageContent> loadedPages, Path source) {
        unsavedChanges.expectBaseline();
        flow.setLoading(true);
        Motion.setQuiet(true);
        try {
            doLoadDocument(loadedPages, source);
        } finally {
            flow.setLoading(false);
            Motion.setQuiet(false);
        }
        floatingShortcuts.reset();
        for (Page p : new ArrayList<>(pages))
            flow.schedule(p);
        viewport.showTop();
        flow.placeCaret(0);
    }

    private void doLoadDocument(List<PageContent> loadedPages, Path source) {
        CodeRunController.resetApproval();
        codeRunner.closeAll();
        headerFooter.stop();
        session.setCurrentFile(source);
        pagesContainer.getChildren().clear();
        pages.clear();

        if (!loadedPages.isEmpty()) {
            PageContent first = loadedPages.get(0);
            AppSettings.getInstance().setShowPageNumbers(first.showPageNumbers);
            HeaderFooter.getInstance().set(first.headerFooter);
            if (AppSettings.areMarginsValid(first.marginLeftCm, first.marginTopCm,
                    first.marginRightCm, first.marginBottomCm)) {
                AppSettings.getInstance().setMarginsCm(first.marginLeftCm, first.marginTopCm,
                        first.marginRightCm, first.marginBottomCm);
            }
        }

        for (PageContent content : loadedPages) {
            Page page = createPage();
            page.setFlow(content.continuation, content.joinsPrevious);
            Margins margins = new Margins(content.marginLeftCm, content.marginTopCm, content.marginRightCm,
                    content.marginBottomCm);
            if (margins.isValid())
                page.setMargins(margins);
            PageContent.populate(page.getEditor(), content.paragraphs);
            Map<Layerable, Integer> levels = new HashMap<>();

            for (FloatingContent item : content.floating()) {
                Layerable overlay = item.createOn(page, this::setupCell);
                if (overlay != null)
                    levels.put(overlay, item.getLevel() != null ? item.getLevel() : 0);
            }
            page.orderLayers(levels);

            if (content.landscape != (page.getPane().getWidth() > page.getPane().getHeight())) {
                new ToggleOrientation(page).execute();
            }
        }
        clampTranslate();
    }

    private Page createPageAfter(Page previous) {
        Page created = createPage(pages.indexOf(previous) + 1);
        if (previous.getPane().getPrefWidth() > previous.getPane().getPrefHeight())
            new ToggleOrientation(created).execute();
        created.setMargins(previous.getMargins());
        return created;
    }

    private void scrollCaretIntoView(RichTextArea editor) {
        editor.caretBoundsNow().ifPresent(this::scrollIntoView);
    }

    private void scrollIntoView(Bounds target) {
        Bounds view = stackPane.localToScreen(stackPane.getLayoutBounds());
        double margin = 60;
        double dy = 0;
        if (target.getMaxY() > view.getMaxY() - margin)
            dy = -(target.getMaxY() - (view.getMaxY() - margin));
        else if (target.getMinY() < view.getMinY() + margin)
            dy = (view.getMinY() + margin) - target.getMinY();
        if (dy != 0)
            viewport.scrollTo(pagesContainer.getTranslateX(), pagesContainer.getTranslateY() + dy);
    }

    private Page createPage() {
        return createPage(pages.size());
    }

    private Page createPage(int index) {
        NewPage action = new NewPage(pagesContainer, index);
        action.execute();
        Page created = action.getCreatedPage();
        setupPage(created, index);
        return created;
    }

    private void applyMarginsToAllPages() {
        Margins wanted = AppSettings.getInstance().getMargins();
        for (Page p : pages) {
            Margins changed = p.getMargins().change(appliedMargins, wanted);
            p.setMargins(changed.isValid() ? changed : wanted);
            flow.schedule(p);
        }
        appliedMargins = wanted;
    }

    private void numberPages() {
        for (int i = 0; i < pages.size(); i++)
            pages.get(i).setPageNumber(i + 1);
    }

    private void setupPage(Page page, int index) {
        pages.add(index, page);
        numberPages();
        page.setMargins(AppSettings.getInstance().getMargins());
        headerFooter.track(page);
        attachContextMenu(page);
        codeRunner.track(page);
        new BackslashInputHandler(page.getEditor(), commandRegistry,
                type -> new InsertShape(page, type).execute(),
                () -> new InsertArrow(page).execute(),
                () -> new InsertTable(page, this::setupCell).execute(),
                () -> toc.insert(page.getEditor()));
        toc.track(page);
        new ParagraphKeys(page.getEditor(), page::joinsPrevious, true);
        new CodeBlockStyler(page, flow::chainOf);
        new LinkHandler(page.getEditor());
        new TextSelectionMover(page, this::setupCell);
        new SmoothCaret(page);
        floatingShortcuts.track(page);
        flow.track(page);
    }

    private void setupCell(RichTextArea cell) {
        floatingShortcuts.trackText(cell);
        new BackslashInputHandler(cell, commandRegistry);
        new ParagraphKeys(cell, () -> false, false);
        ListUpdater.install(cell);
        cell.plainTextChanges().subscribe(c -> spelling.documentChanged());
        new LinkHandler(cell);
    }

    @FXML
    private void handleNewPage() {
        Page page = createPage();
        pagesContainer.applyCss();
        pagesContainer.layout();
        viewport.reveal(page.getPane());
        page.getEditor().requestFocus();
    }

    @FXML
    private void handleHelp() {
        new Help(stackPane.getScene().getWindow()).execute();
    }

    @FXML
    private void handleSettings(ActionEvent event) {
        Node source = (Node) event.getSource();
        new Settings(source).execute();
    }
}