package com.obninsk.custommusic.gui;

import net.minecraft.client.gui.GuiGraphics;
import com.obninsk.custommusic.music.*;
import com.obninsk.custommusic.util.Texts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Единый экран плеера в стиле MusicBee.
 * Layout:
 *   Top bar: search, view switch, rescan, open folder
 *   Left: folder/artist/album tree
 *   Center: track table with column headers
 *   Right: now playing queue + track info
 *   Bottom: playback controls + progress + volume
 */
public class MusicBeeScreen extends Screen implements AudioPlayerManager.PlaybackListener, MusicLibraryManager.LibraryListener {

    private MusicLibraryManager library;
    private PlaylistManager playlistManager;
    private AudioPlayerManager playerManager;

    // Layout
    private static final int TOP_BAR_H = 26;
    private static final int BOTTOM_BAR_H = 34;
    private static final int HEADER_H = 13;
    private static final int ROW_H = 12;
    private static final int MARGIN = 4;
    private static final int GAP = 4;
    private static final int TREE_INDENT = 10;
    private static final int LEFT_PANEL_MIN = 130;
    private static final int LEFT_PANEL_MAX = 280;
    private static final int RIGHT_PANEL_MIN = 160;
    private static final int RIGHT_PANEL_MAX = 300;

    // Colors (ARGB)
    private static final int C_BG = 0xFF151515;
    private static final int C_PANEL = 0xFF1E1E1E;
    private static final int C_HEADER = 0xFF2A2A2A;
    private static final int C_BORDER = 0xFF3A3A3A;
    private static final int C_ROW_EVEN = 0xFF222222;
    private static final int C_ROW_ODD = 0xFF1A1A1A;
    private static final int C_HOVER = 0xFF333333;
    private static final int C_SELECTED = 0xFF3E4A5E;
    private static final int C_PLAYING = 0xFF2D5A3D;
    private static final int C_TEXT = 0xFFE0E0E0;
    private static final int C_TEXT_DIM = 0xFFAAAAAA;
    private static final int C_ACCENT = 0xFF5A9FD4;
    private static final int C_GREEN = 0xFF55FF55;
    private static final int C_YELLOW = 0xFFFFFF55;

    private int leftPanelW, rightPanelW;
    private int centerX, centerW, centerY, centerH;
    private int treeY, treeH, tableY, tableH;
    private int rightY, rightH, infoY, queueH;

    // Tree
    private TreeNode rootNode;
    private TreeNode selectedNode;
    private final List<TreeNode> flatTree = new ArrayList<>();
    private int treeScroll = 0;

    // Table
    private enum ViewMode { FOLDERS, ARTISTS, ALBUMS, ALL }
    private ViewMode viewMode = ViewMode.FOLDERS;
    private final List<Track> displayedTracks = new ArrayList<>();
    private int tableScroll = 0;

    private enum SortColumn { TRACK, TITLE, ARTIST, FOLDER, ALBUM, YEAR, RATING, TIME, FORMAT }
    private SortColumn sortColumn = SortColumn.TRACK;
    private boolean sortAsc = true;

    // Right panel
    private int queueScroll = 0;
    private int topBarEndX = 0;
    private int bottomControlsEndX = 0;

    // Widgets
    private EditBox searchBox;
    private Button playPauseButton;
    private Button modeButton;
    private String statusMessage = "";
    private long statusMessageTime = 0;

    public MusicBeeScreen() {
        super(Texts.tc("custommusic.title"));
        this.library = MusicLibraryManager.getInstance();
        this.playlistManager = PlaylistManager.getInstance();
        this.playerManager = AudioPlayerManager.getInstance();
    }

    @Override
    protected void init() {
        super.init();
        playerManager.setListener(this);
        library.addListener(this);

        // Force sequential order on open so the queue matches the displayed list by default
        playlistManager.setPlayMode(PlayMode.SEQUENTIAL);

        String cfgMode = com.obninsk.custommusic.config.ModConfig.defaultViewMode();
        try {
            viewMode = ViewMode.valueOf(cfgMode.toUpperCase(Locale.ROOT));
        } catch (Exception ignored) {
            viewMode = ViewMode.FOLDERS;
        }

        recalcLayout();
        buildTree();
        sortColumn = defaultSortForView(viewMode);
        sortAsc = true;
        refreshDisplayedTracks();

        if (library.isScanning()) {
            setStatus(Texts.tr("custommusic.status.scanning"));
        } else if (displayedTracks.isEmpty()) {
            setStatus(Texts.tr("custommusic.status.no_tracks_refresh"));
        }

        // Top bar widgets
        int topY = (TOP_BAR_H - 16) / 2;
        searchBox = new EditBox(this.font, MARGIN, topY, Math.min(150, leftPanelW - MARGIN * 2 - 50), 16, Component.literal("Search"));
        searchBox.setValue("");
        searchBox.setSuggestion(Texts.tr("custommusic.search.placeholder"));
        searchBox.setResponder(s -> {
            if (s != null && !s.isEmpty()) searchBox.setSuggestion(null);
            else searchBox.setSuggestion(Texts.tr("custommusic.search.placeholder"));
            refreshDisplayedTracks();
        });
        addRenderableWidget(searchBox);

        int clearX = MARGIN + searchBox.getWidth() + 2;
        addRenderableWidget(GuiWidgets.button(clearX, topY, 44, 16, Texts.tc("custommusic.btn.reset"), b -> {
            searchBox.setValue("");
            refreshDisplayedTracks();
        }));

        int btnH = 16;
        int btnY = topY;
        int x = leftPanelW + MARGIN;
        addRenderableWidget(GuiWidgets.button(x, btnY, 50, btnH, Texts.tc("custommusic.btn.folders"), b -> setViewMode(ViewMode.FOLDERS)));
        x += 54;
        addRenderableWidget(GuiWidgets.button(x, btnY, 60, btnH, Texts.tc("custommusic.btn.artists"), b -> setViewMode(ViewMode.ARTISTS)));
        x += 64;
        addRenderableWidget(GuiWidgets.button(x, btnY, 60, btnH, Texts.tc("custommusic.btn.albums"), b -> setViewMode(ViewMode.ALBUMS)));
        x += 64;
        addRenderableWidget(GuiWidgets.button(x, btnY, 50, btnH, Texts.tc("custommusic.btn.all"), b -> setViewMode(ViewMode.ALL)));
        x += 54 + 10;
        addRenderableWidget(GuiWidgets.button(x, btnY, 60, btnH, Texts.tc("custommusic.btn.refresh"), b -> rescan()));
        x += 64;
        addRenderableWidget(GuiWidgets.button(x, btnY, 60, btnH, Texts.tc("custommusic.btn.folder"), b -> openMusicFolder()));
        topBarEndX = x + 60;

        // Bottom bar widgets
        int by = this.height - BOTTOM_BAR_H + (BOTTOM_BAR_H - 20) / 2;
        int cx = MARGIN;
        addRenderableWidget(GuiWidgets.button(cx, by, 34, 20, Component.literal("|<<"), b -> prevTrack()));
        cx += 38;
        playPauseButton = addRenderableWidget(GuiWidgets.button(cx, by, 50, 20,
                Component.literal(playerManager.isPlaying() && !playerManager.isPaused() ? "||" : ">"), b -> togglePlayPause()));
        cx += 54;
        addRenderableWidget(GuiWidgets.button(cx, by, 34, 20, Component.literal(">>|"), b -> nextTrack()));
        cx += 42;
        modeButton = addRenderableWidget(GuiWidgets.button(cx, by, 104, 20,
                Component.translatable(playlistManager.getPlayMode().getLangKey()), b -> cycleMode()));
        cx += 112;
        addRenderableWidget(GuiWidgets.button(cx, by, 28, 20, Component.literal("-") , b -> changeVolume(-0.1f)));
        cx += 32;
        addRenderableWidget(GuiWidgets.button(cx, by, 28, 20, Component.literal("+") , b -> changeVolume(0.1f)));
        bottomControlsEndX = cx + 28;
        int toggleX = this.width - MARGIN - 80;
        addRenderableWidget(GuiWidgets.button(toggleX, infoY, 78, HEADER_H,
                Component.translatable(com.obninsk.custommusic.config.ModConfig.showFolderInInfo()
                        ? "custommusic.info.folder" : "custommusic.info.album"), b -> {
                    boolean showFolder = !com.obninsk.custommusic.config.ModConfig.showFolderInInfo();
                    com.obninsk.custommusic.config.ModConfig.CLIENT.showFolderInInfo.set(showFolder);
                    com.obninsk.custommusic.config.ModConfig.CLIENT.showFolderInInfo.save();
                    b.setMessage(Component.translatable(showFolder ? "custommusic.info.folder" : "custommusic.info.album"));
                }));

        setInitialFocus(searchBox);
    }

    private void recalcLayout() {
        int usableW = this.width - MARGIN * 2;
        leftPanelW = Mth.clamp((int)(usableW * 0.18), LEFT_PANEL_MIN, LEFT_PANEL_MAX);
        rightPanelW = Mth.clamp((int)(usableW * 0.23), RIGHT_PANEL_MIN, RIGHT_PANEL_MAX);
        centerW = usableW - leftPanelW - rightPanelW - GAP * 2;
        centerX = MARGIN + leftPanelW + GAP;
        centerY = TOP_BAR_H + MARGIN;
        centerH = this.height - TOP_BAR_H - BOTTOM_BAR_H - MARGIN * 2;

        treeY = centerY;
        treeH = centerH;

        tableY = centerY + 56; // header with cover/info
        tableH = centerH - 56;

        rightY = centerY;
        rightH = centerH;
        queueH = rightH / 2;
        infoY = rightY + queueH + GAP;
    }

    // ==================== Tree ====================

    private static class TreeNode {
        String name;
        TreeNode parent;
        final List<TreeNode> children = new ArrayList<>();
        boolean expanded = true;
        Object data; // FolderNode, Artist, Album name, or null
        int trackCount = 0;
        boolean isAllTracks = false;
        boolean isSection = false;

        TreeNode(String name, TreeNode parent) {
            this.name = name;
            this.parent = parent;
        }

        void addChild(TreeNode child) { children.add(child); }
    }

    private void buildTree() {
        String prevPath = selectedNode != null ? getNodePath(selectedNode) : null;

        rootNode = new TreeNode(Texts.tr("custommusic.tree.root"), null);
        rootNode.isSection = true;
        rootNode.trackCount = library.getAllTracks().size();

        TreeNode allTracks = new TreeNode(Texts.tr("custommusic.view.all_tracks"), rootNode);
        allTracks.isAllTracks = true;
        allTracks.trackCount = library.getAllTracks().size();
        rootNode.addChild(allTracks);
        selectedNode = allTracks;

        if (viewMode == ViewMode.FOLDERS || viewMode == ViewMode.ALL) {
            FolderNode folderRoot = library.getFolderTree();
            if (folderRoot != null) {
                TreeNode folders = new TreeNode(Texts.tr("custommusic.btn.folders"), rootNode);
                folders.isSection = true;
                folders.trackCount = folderRoot.getTotalTrackCountRecursive();
                rootNode.addChild(folders);
                for (FolderNode child : folderRoot.getChildren()) {
                    folders.addChild(buildFolderNode(child, folders));
                }
            }
        }

        if (viewMode == ViewMode.ARTISTS || viewMode == ViewMode.ALL) {
            TreeNode artists = new TreeNode(Texts.tr("custommusic.list.artists"), rootNode);
            artists.isSection = true;
            rootNode.addChild(artists);
            for (String name : library.getArtistNamesSorted()) {
                Artist artist = library.getArtist(name);
                if (artist == null) continue;
                TreeNode an = new TreeNode(name, artists);
                an.data = artist;
                an.trackCount = artist.getAllTracks().size();
                artists.addChild(an);
            }
        }

        if (viewMode == ViewMode.ALBUMS || viewMode == ViewMode.ALL) {
            TreeNode albums = new TreeNode(Texts.tr("custommusic.list.albums"), rootNode);
            albums.isSection = true;
            rootNode.addChild(albums);
            for (String name : library.getAlbumNames()) {
                TreeNode aln = new TreeNode(name, albums);
                aln.data = name;
                aln.trackCount = (int) library.getAllTracks().stream().filter(t -> t.getAlbum().equals(name)).count();
                albums.addChild(aln);
            }
        }

        flattenTree();

        // Try to restore previous selection by path
        if (prevPath != null) {
            TreeNode restored = findNodeByPath(rootNode, prevPath);
            if (restored != null) selectedNode = restored;
        }
    }

    private String getNodePath(TreeNode node) {
        StringBuilder sb = new StringBuilder();
        TreeNode cur = node;
        while (cur != null) {
            if (!sb.isEmpty()) sb.insert(0, "/");
            sb.insert(0, cur.name);
            cur = cur.parent;
        }
        return sb.toString();
    }

    private TreeNode findNodeByPath(TreeNode root, String path) {
        if (root == null || path == null) return null;
        if (getNodePath(root).equals(path)) return root;
        for (TreeNode child : root.children) {
            TreeNode found = findNodeByPath(child, path);
            if (found != null) return found;
        }
        return null;
    }

    private TreeNode buildFolderNode(FolderNode folder, TreeNode parent) {
        TreeNode node = new TreeNode(folder.getName(), parent);
        node.data = folder;
        node.trackCount = folder.getTotalTrackCountRecursive();
        for (FolderNode child : folder.getChildren()) {
            node.addChild(buildFolderNode(child, node));
        }
        return node;
    }

    private void flattenTree() {
        flatTree.clear();
        for (TreeNode child : rootNode.children) {
            flattenRecursive(child, 0);
        }
    }

    private void flattenRecursive(TreeNode node, int depth) {
        flatTree.add(node);
        if (node.expanded) {
            for (TreeNode child : node.children) {
                flattenRecursive(child, depth + 1);
            }
        }
    }

    // ==================== Display / Sort ====================

    private void setViewMode(ViewMode mode) {
        this.viewMode = mode;
        buildTree();
        sortColumn = defaultSortForView(mode);
        sortAsc = true;
        refreshDisplayedTracks();
    }

    private SortColumn defaultSortForView(ViewMode mode) {
        return switch (mode) {
            case FOLDERS -> SortColumn.FOLDER;
            case ARTISTS -> SortColumn.ARTIST;
            case ALBUMS -> SortColumn.ALBUM;
            case ALL -> SortColumn.FOLDER;
        };
    }

    private void refreshDisplayedTracks() {
        displayedTracks.clear();
        List<Track> base;
        if (selectedNode == null || selectedNode.isAllTracks) {
            base = new ArrayList<>(library.getAllTracks());
        } else if (selectedNode.data instanceof FolderNode fn) {
            base = fn.getAllTracksRecursive();
        } else if (selectedNode.data instanceof Artist artist) {
            base = new ArrayList<>(artist.getAllTracks());
        } else if (selectedNode.data instanceof String albumName) {
            base = library.getAllTracks().stream()
                    .filter(t -> t.getAlbum().equals(albumName))
                    .collect(Collectors.toList());
        } else {
            base = new ArrayList<>(library.getAllTracks());
        }

        String query = searchBox != null ? searchBox.getValue().toLowerCase(Locale.ROOT).trim() : "";
        if (!query.isEmpty()) {
            base = base.stream().filter(t ->
                    t.getTitle().toLowerCase(Locale.ROOT).contains(query) ||
                    t.getArtist().toLowerCase(Locale.ROOT).contains(query) ||
                    t.getAlbum().toLowerCase(Locale.ROOT).contains(query) ||
                    t.getFile().getName().toLowerCase(Locale.ROOT).contains(query)
            ).collect(Collectors.toList());
        }

        displayedTracks.addAll(base);
        sortTracks();
        tableScroll = 0;
    }

    private void sortTracks() {
        Comparator<Track> comp;
        switch (sortColumn) {
            case TRACK -> comp = Comparator.comparingInt(Track::getTrackNumber);
            case TITLE -> comp = Comparator.comparing(Track::getTitle, String.CASE_INSENSITIVE_ORDER);
            case ARTIST -> comp = Comparator.comparing(Track::getArtist, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(Track::getAlbum, String.CASE_INSENSITIVE_ORDER)
                    .thenComparingInt(Track::getTrackNumber);
            case FOLDER -> comp = Comparator.comparing(Track::getFolderPath, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(Track::getAlbum, String.CASE_INSENSITIVE_ORDER)
                    .thenComparingInt(Track::getTrackNumber);
            case ALBUM -> comp = Comparator.comparing(Track::getAlbum, String.CASE_INSENSITIVE_ORDER)
                    .thenComparingInt(Track::getTrackNumber);
            case YEAR -> comp = Comparator.comparing(t -> t.getYear() == null ? "" : t.getYear());
            case RATING -> comp = Comparator.comparingInt(Track::getRating);
            case TIME -> comp = Comparator.comparingLong(Track::getDurationSeconds);
            case FORMAT -> comp = Comparator.comparing(t -> t.getFormat().getExt());
            default -> comp = Comparator.comparingInt(Track::getTrackNumber);
        }
        if (!sortAsc) comp = comp.reversed();
        displayedTracks.sort(comp);
    }

    // ==================== Actions ====================

    private void rescan() {
        setStatus(Texts.tr("custommusic.status.scanning_short"));
        library.scanAsync().thenRun(() -> Minecraft.getInstance().execute(() -> {
            buildTree();
            refreshDisplayedTracks();
            setStatus(Texts.tr("custommusic.status.found", library.getAllTracks().size()));
        }));
    }

    private void openMusicFolder() {
        try {
            net.minecraft.Util.getPlatform().openUri(library.getMusicFolder().toURI());
        } catch (Exception e) {
            setStatus(Texts.tr("custommusic.status.folder", library.getMusicFolder().getAbsolutePath()));
        }
    }

    private void playTrack(Track track, int index) {
        playlistManager.setQueue(new ArrayList<>(displayedTracks), index);
        playerManager.play(track);
    }

    private void togglePlayPause() {
        if (playerManager.isPlaying()) {
            playerManager.togglePause();
        } else {
            Track cur = playlistManager.getCurrentTrack();
            if (cur != null) playerManager.play(cur);
            else if (!displayedTracks.isEmpty()) playTrack(displayedTracks.get(0), 0);
            else setStatus(Texts.tr("custommusic.status.no_tracks"));
        }
    }

    private void nextTrack() {
        Track next = playlistManager.next();
        if (next != null) playerManager.play(next);
        else setStatus(Texts.tr("custommusic.status.queue_end"));
    }

    private void prevTrack() {
        Track prev = playlistManager.previous();
        if (prev != null) playerManager.play(prev);
        else setStatus(Texts.tr("custommusic.status.no_prev"));
    }

    private void cycleMode() {
        PlayMode next = playlistManager.getPlayMode().next();
        playlistManager.setPlayMode(next);
        if (modeButton != null) modeButton.setMessage(Component.translatable(next.getLangKey()));
        setStatus(Texts.tr("custommusic.status.mode", Texts.tr(next.getLangKey())));
    }

    private void changeVolume(float delta) {
        playerManager.setVolume(playerManager.getVolume() + delta);
        setStatus(String.format(Texts.tr("custommusic.status.volume"), (int)(playerManager.getVolume() * 100)));
    }

    // ==================== Rendering ====================

    // Screen.render calls renderBackground again on 1.21.1. We draw the vanilla
    // background explicitly before the panels; the later call must not blur them.
    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float partialTicks) {
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTicks) {
        recalcLayout();
        super.renderBackground(g, mx, my, partialTicks);

        // Draw backgrounds first, then widgets on top
        renderTopBar(g, mx, my);
        renderBottomBar(g, mx, my);
        drawPanel(g, MARGIN, TOP_BAR_H, leftPanelW, this.height - TOP_BAR_H - BOTTOM_BAR_H, C_PANEL);
        drawPanel(g, centerX, centerY, centerW, centerH, C_PANEL);
        drawPanel(g, this.width - MARGIN - rightPanelW, centerY, rightPanelW, centerH, C_PANEL);

        renderTreePanel(g, mx, my);
        renderCenterHeader(g);
        renderTable(g, mx, my);
        renderRightPanel(g, mx, my);
        super.render(g, mx, my, partialTicks);

        if (!statusMessage.isEmpty() && System.currentTimeMillis() - statusMessageTime < 4000) {
            g.drawString(font, statusMessage, MARGIN, this.height - BOTTOM_BAR_H - 12, C_YELLOW);
        }
    }

    private void drawPanel(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + h, color);
        g.fill(x, y, x + w, y + 1, C_BORDER);
        g.fill(x, y + h - 1, x + w, y + h, C_BORDER);
        g.fill(x, y, x + 1, y + h, C_BORDER);
        g.fill(x + w - 1, y, x + w, y + h, C_BORDER);
    }

    private void renderTopBar(GuiGraphics g, int mx, int my) {
        g.fill(0, 0, this.width, TOP_BAR_H, C_HEADER);
        g.fill(0, TOP_BAR_H - 1, this.width, TOP_BAR_H, C_BORDER);
        String title = Texts.tr("custommusic.title");
        int titleW = font.width(title);
        int titleX = this.width / 2 - titleW / 2;
        if (titleX > topBarEndX + 4) {
            g.drawString(font, title, titleX, 9, C_ACCENT);
        }
    }

    private void renderTreePanel(GuiGraphics g, int mx, int my) {
        int x = MARGIN;
        int y = treeY;
        int w = leftPanelW;
        int h = treeH;

        // Header
        g.fill(x, y, x + w, y + HEADER_H, C_HEADER);
        g.drawString(font, Texts.tr("custommusic.panel.library"), x + 4, y + 3, C_TEXT);
        y += HEADER_H;
        h -= HEADER_H;

        int visible = Math.max(1, h / ROW_H);
        treeScroll = Mth.clamp(treeScroll, 0, Math.max(0, flatTree.size() - visible));

        for (int i = 0; i < visible; i++) {
            int idx = treeScroll + i;
            if (idx >= flatTree.size()) break;
            TreeNode node = flatTree.get(idx);
            int rowY = y + i * ROW_H;
            boolean hovered = mx >= x && mx < x + w && my >= rowY && my < rowY + ROW_H;
            boolean selected = node == selectedNode;
            int bg = selected ? C_SELECTED : hovered ? C_HOVER : (i % 2 == 0 ? C_ROW_EVEN : C_ROW_ODD);
            g.fill(x, rowY, x + w, rowY + ROW_H, bg);

            int indent = getNodeDepth(node) * TREE_INDENT;
            int textX = x + 4 + indent;

            // expand icon
            if (!node.children.isEmpty()) {
                String icon = node.expanded ? "-" : "+";
                g.drawString(font, icon, textX, rowY + 2, C_TEXT_DIM);
                textX += 10;
            }

            String name = node.name;
            if (!node.children.isEmpty() || node.trackCount > 0) {
                name += " (" + node.trackCount + ")";
            }
            if (font.width(name) > w - (textX - x) - 6) {
                name = font.plainSubstrByWidth(name, w - (textX - x) - 12) + "..";
            }
            int col = node.isSection ? C_ACCENT : (selected ? 0xFFFFFFFF : C_TEXT);
            g.drawString(font, name, textX, rowY + 2, col);
        }
    }

    private int getNodeDepth(TreeNode node) {
        int d = 0;
        TreeNode p = node.parent;
        while (p != null && p != rootNode) {
            d++;
            p = p.parent;
        }
        return d;
    }

    private void renderCenterHeader(GuiGraphics g) {
        int x = centerX;
        int y = centerY;
        int w = centerW;
        int hh = 56;

        g.fill(x, y, x + w, y + hh, C_HEADER);
        // Cover placeholder
        g.fill(x + 6, y + 6, x + 44, y + 44, 0xFF333333);
        g.drawString(font, "♪", x + 18, y + 16, C_ACCENT);

        String header = selectedNode != null ? selectedNode.name : Texts.tr("custommusic.view.all_tracks");
        String searchText = (searchBox != null && !searchBox.getValue().isBlank())
                ? Texts.tr("custommusic.status.search_indicator", searchBox.getValue()) : "";
        String stats = String.format(Texts.tr("custommusic.status.stats"),
                displayedTracks.size(),
                library.getDurationFormatted(displayedTracks.stream().mapToLong(Track::getDurationSeconds).sum()),
                searchText);
        g.drawString(font, header, x + 50, y + 10, 0xFFFFFFFF);
        g.drawString(font, stats, x + 50, y + 24, C_TEXT_DIM);
        String viewText = Texts.tr("custommusic.status.view") + switch (viewMode) {
            case FOLDERS -> Texts.tr("custommusic.btn.folders");
            case ARTISTS -> Texts.tr("custommusic.btn.artists");
            case ALBUMS -> Texts.tr("custommusic.btn.albums");
            case ALL -> Texts.tr("custommusic.btn.all");
        };
        g.drawString(font, viewText, x + 50, y + 38, C_TEXT_DIM);
    }

    private void renderTable(GuiGraphics g, int mx, int my) {
        int x = centerX;
        int y = tableY;
        int w = centerW;
        int h = tableH;

        // Column headers
        g.fill(x, y, x + w, y + HEADER_H, C_HEADER);
        int[] colWidths = computeColumnWidths(w);
        int[] colX = new int[COLUMNS.length];
        int cx = x;
        for (int i = 0; i < COLUMNS.length; i++) {
            colX[i] = cx;
            String label = COLUMNS[i].label;
            if (sortColumn == COLUMNS[i].col) {
                label += (sortAsc ? " ▲" : " ▼");
            }
            label = fitText(label, Math.max(0, colWidths[i] - 6));
            g.drawString(font, label, cx + 3, y + 3, C_TEXT);
            cx += colWidths[i];
            g.fill(cx - 1, y, cx, y + HEADER_H, C_BORDER);
        }
        y += HEADER_H;
        h -= HEADER_H;

        // Rows
        int visible = Math.max(1, h / ROW_H);
        tableScroll = Mth.clamp(tableScroll, 0, Math.max(0, displayedTracks.size() - visible));
        Track current = playerManager.getNowPlaying();

        for (int i = 0; i < visible; i++) {
            int idx = tableScroll + i;
            if (idx >= displayedTracks.size()) break;
            Track t = displayedTracks.get(idx);
            int rowY = y + i * ROW_H;
            boolean hovered = mx >= x && mx < x + w && my >= rowY && my < rowY + ROW_H;
            boolean playing = current != null && current.equals(t);
            int bg = playing ? C_PLAYING : hovered ? C_HOVER : (i % 2 == 0 ? C_ROW_EVEN : C_ROW_ODD);
            g.fill(x, rowY, x + w, rowY + ROW_H, bg);

            cx = x;
            String[] cells = formatCells(t, idx + 1);
            for (int c = 0; c < cells.length; c++) {
                String txt = cells[c];
                int cw = colWidths[c];
                txt = fitText(txt, Math.max(0, cw - 6));
                int col = playing ? C_GREEN : (hovered ? 0xFFFFFFFF : C_TEXT);
                g.drawString(font, txt, cx + 3, rowY + 2, col);
                cx += cw;
            }
        }
    }

    private record ColumnDef(SortColumn col, String label, int minW, int weight) {}
    private static final ColumnDef[] COLUMNS = {
            new ColumnDef(SortColumn.TRACK, Texts.tr("custommusic.col.track"), 28, 0),
            new ColumnDef(SortColumn.TITLE, Texts.tr("custommusic.col.title"), 120, 3),
            new ColumnDef(SortColumn.ARTIST, Texts.tr("custommusic.col.artist"), 90, 2),
            new ColumnDef(SortColumn.FOLDER, Texts.tr("custommusic.col.folder"), 70, 1),
            new ColumnDef(SortColumn.ALBUM, Texts.tr("custommusic.col.album"), 90, 2),
            new ColumnDef(SortColumn.YEAR, Texts.tr("custommusic.col.year"), 36, 0),
            new ColumnDef(SortColumn.RATING, "★", 40, 0),
            new ColumnDef(SortColumn.TIME, Texts.tr("custommusic.col.time"), 48, 0),
            new ColumnDef(SortColumn.FORMAT, Texts.tr("custommusic.col.format"), 50, 0)
    };

    // All columns together must fit exactly inside the table, even at small GUI sizes.
    private int[] computeColumnWidths(int totalW) {
        int[] widths = new int[COLUMNS.length];
        int available = Math.max(0, totalW);
        int minimum = 0, weight = 0, used = 0;
        for (ColumnDef c : COLUMNS) { minimum += c.minW; weight += c.weight; }
        if (available < minimum) {
            for (int i = 0; i < widths.length; i++) {
                widths[i] = (int)((long)available * COLUMNS[i].minW / minimum);
                used += widths[i];
            }
        } else {
            int extra = available - minimum;
            for (int i = 0; i < widths.length; i++) {
                widths[i] = COLUMNS[i].minW + extra * COLUMNS[i].weight / weight;
                used += widths[i];
            }
        }
        for (int i = 0; used < available; i = (i + 1) % widths.length) { widths[i]++; used++; }
        return widths;
    }

    private String fitText(String text, int width) {
        if (text == null || width <= 0) return "";
        if (font.width(text) <= width) return text;
        String dots = "..";
        if (font.width(dots) > width) return font.plainSubstrByWidth(text, width);
        return font.plainSubstrByWidth(text, width - font.width(dots)) + dots;
    }

    private String infoDetail(Track track) {
        if (!com.obninsk.custommusic.config.ModConfig.showFolderInInfo()) return track.getAlbum();
        java.io.File parent = track.getFile() == null ? null : track.getFile().getParentFile();
        return parent == null ? "" : parent.getName();
    }

    private String[] formatCells(Track t, int displayNo) {
        String folder = t.getFolderPath();
        if (folder.isEmpty()) folder = t.getFile().getParentFile() != null ? t.getFile().getParentFile().getName() : "";
        return new String[] {
                t.getTrackNumber() > 0 ? String.valueOf(t.getTrackNumber()) : String.valueOf(displayNo),
                t.getTitle(),
                t.getArtist(),
                folder,
                t.getAlbum(),
                t.getYear() != null ? t.getYear() : "",
                "★".repeat(t.getRating()) + "☆".repeat(Math.max(0, 5 - t.getRating())),
                t.getDurationFormatted(),
                t.getFormat().getExt().toUpperCase(Locale.ROOT)
        };
    }

    private void renderRightPanel(GuiGraphics g, int mx, int my) {
        int x = this.width - MARGIN - rightPanelW;
        int y = rightY;
        int w = rightPanelW;

        // Now playing queue
        g.fill(x, y, x + w, y + HEADER_H, C_HEADER);
        g.drawString(font, Texts.tr("custommusic.panel.queue"), x + 4, y + 3, C_TEXT);
        y += HEADER_H;
        int qh = queueH - HEADER_H;
        g.fill(x, y, x + w, y + qh, C_ROW_ODD);

        List<Track> queue = playlistManager.getCurrentQueue();
        int currentIdx = playlistManager.getCurrentIndex();
        int visible = Math.max(1, qh / ROW_H);
        queueScroll = Mth.clamp(queueScroll, 0, Math.max(0, queue.size() - visible));

        int queueBottom = y + qh;
        for (int i = 0; i < visible; i++) {
            int idx = queueScroll + i;
            if (idx >= queue.size()) break;
            Track t = queue.get(idx);
            int rowY = y + i * ROW_H;
            if (rowY + ROW_H > queueBottom) break;
            boolean isCurrent = idx == currentIdx;
            int bg = isCurrent ? C_PLAYING : (i % 2 == 0 ? C_ROW_EVEN : C_ROW_ODD);
            g.fill(x, rowY, x + w, rowY + ROW_H, bg);
            String txt = (idx + 1) + ". " + t.getArtist() + " - " + t.getTitle();
            if (font.width(txt) > w - 8) txt = font.plainSubstrByWidth(txt, w - 14) + "..";
            int col = isCurrent ? C_GREEN : C_TEXT;
            g.drawString(font, txt, x + 3, rowY + 2, col);
        }

        // Track info
        y = infoY;
        g.fill(x, y, x + w, y + HEADER_H, C_HEADER);
        g.drawString(font, Texts.tr("custommusic.panel.about"), x + 4, y + 3, C_TEXT);
        y += HEADER_H;
        int infoH = rightH - queueH - GAP - HEADER_H;
        g.fill(x, y, x + w, y + infoH, C_ROW_ODD);

        Track now = playerManager.getNowPlaying();
        if (now != null) {
            // Cover placeholder
            boolean roomForCover = infoH >= 96;
            if (roomForCover) {
                g.fill(x + (w - 64) / 2, y + 6, x + (w - 64) / 2 + 64, y + 70, 0xFF333333);
                g.drawString(font, "♪", x + (w - 64) / 2 + 26, y + 26, C_ACCENT);
            }
            int ty = roomForCover ? y + 78 : y + 4;
            if (ty < y + infoH - 2) drawCentered(g, now.getTitle(), x + w / 2, ty, 0xFFFFFFFF, w - 8);
            ty += 12;
            if (ty < y + infoH - 2) drawCentered(g, now.getArtist(), x + w / 2, ty, C_TEXT_DIM, w - 8);
            ty += 12;
            if (ty < y + infoH - 2) drawCentered(g, infoDetail(now), x + w / 2, ty, C_TEXT_DIM, w - 8);
            ty += 14;
            String meta = now.getFormat().getExt().toUpperCase(Locale.ROOT) + " · " + now.getDurationFormatted();
            if (now.getBitrate() > 0) meta += " · " + now.getBitrate() + "kbps";
            if (ty < y + infoH - 2) drawCentered(g, meta, x + w / 2, ty, C_TEXT_DIM, w - 8);
        } else {
            drawCentered(g, Texts.tr("custommusic.status.nothing_playing"), x + w / 2, y + infoH / 2, C_TEXT_DIM, w - 8);
        }
    }

    private void drawCentered(GuiGraphics g, String text, int cx, int y, int color, int maxW) {
        if (font.width(text) > maxW) text = font.plainSubstrByWidth(text, maxW - 8) + "..";
        g.drawString(font, text, cx - font.width(text) / 2, y, color);
    }

    private void renderBottomBar(GuiGraphics g, int mx, int my) {
        int y = this.height - BOTTOM_BAR_H;
        g.fill(0, y, this.width, y + BOTTOM_BAR_H, C_HEADER);
        g.fill(0, y, this.width, y + 1, C_BORDER);

        Track now = playerManager.getNowPlaying();
        String trackLine = now != null ? now.getArtist() + " - " + now.getTitle() : Texts.tr("custommusic.status.no_playback");
        g.drawString(font, fitText(trackLine, Math.max(0, this.width - bottomControlsEndX - 102)), bottomControlsEndX + 6, y + 10, now != null ? C_GREEN : C_TEXT_DIM);

        // Progress bar
        int px = bottomControlsEndX + 6;
        int py = y + 22;
        int pw = Math.max(0, this.width - px - 160);
        int ph = 6;
        g.fill(px, py, px + pw, py + ph, 0xFF444444);
        if (now != null) {
            float ratio = playerManager.getProgressRatio();
            g.fill(px, py, px + (int) (pw * ratio), py + ph, C_ACCENT);
            String time = formatTime(playerManager.getCurrentPositionSeconds()) + " / " + now.getDurationFormatted();
            g.drawString(font, time, px + pw + 6, py - 2, C_TEXT);
        }

        String vol = String.format(Texts.tr("custommusic.status.volume_short"), (int)(playerManager.getVolume() * 100));
        g.drawString(font, vol, this.width - 90, y + 10, C_TEXT_DIM);
    }

    private String formatTime(long seconds) {
        if (seconds < 0) seconds = 0;
        return String.format("%d:%02d", seconds / 60, seconds % 60);
    }

    // ==================== Input ====================

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        // Tree clicks (left button only)
        int tx = MARGIN;
        int ty = treeY + HEADER_H;
        if (button == 0 && mx >= tx && mx < tx + leftPanelW && my >= ty && my < treeY + treeH) {
            int row = (int) ((my - ty) / ROW_H);
            int idx = treeScroll + row;
            if (idx >= 0 && idx < flatTree.size()) {
                TreeNode node = flatTree.get(idx);
                int indent = getNodeDepth(node) * TREE_INDENT;
                int iconX = tx + 4 + indent;
                boolean clickOnExpandIcon = !node.children.isEmpty() && mx >= iconX - 2 && mx < iconX + 8;
                if (clickOnExpandIcon) {
                    node.expanded = !node.expanded;
                    flattenTree();
                } else {
                    selectedNode = node;
                    refreshDisplayedTracks();
                }
            }
            return true;
        }

        // Table header clicks (sort)
        int cx = centerX;
        if (my >= tableY && my < tableY + HEADER_H && mx >= cx && mx < cx + centerW) {
            int[] colWidths = computeColumnWidths(centerW);
            int acc = cx;
            for (int i = 0; i < COLUMNS.length; i++) {
                if (mx >= acc && mx < acc + colWidths[i]) {
                    if (sortColumn == COLUMNS[i].col) sortAsc = !sortAsc;
                    else { sortColumn = COLUMNS[i].col; sortAsc = true; }
                    sortTracks();
                    return true;
                }
                acc += colWidths[i];
            }
        }

        // Table row clicks (left button only)
        int tableBodyY = tableY + HEADER_H;
        if (button == 0 && mx >= centerX && mx < centerX + centerW && my >= tableBodyY && my < tableBodyY + tableH - HEADER_H) {
            int row = (int) ((my - tableBodyY) / ROW_H);
            int idx = tableScroll + row;
            if (idx >= 0 && idx < displayedTracks.size()) {
                playTrack(displayedTracks.get(idx), idx);
            }
            return true;
        }

        // Queue clicks (left button only)
        int qx = this.width - MARGIN - rightPanelW;
        int qy = rightY + HEADER_H;
        if (button == 0 && mx >= qx && mx < qx + rightPanelW && my >= qy && my < qy + queueH - HEADER_H) {
            int row = (int) ((my - qy) / ROW_H);
            List<Track> queue = playlistManager.getCurrentQueue();
            int idx = queueScroll + row;
            if (idx >= 0 && idx < queue.size()) {
                playlistManager.setCurrentIndex(idx);
                playerManager.play(queue.get(idx));
            }
            return true;
        }

        // Progress bar click (left button only)
        if (button == 0) {
            int by = this.height - BOTTOM_BAR_H;
            int px = bottomControlsEndX + 6;
            int py = by + 22;
            int pw = Math.max(0, this.width - px - 160);
            int ph = 6;
            if (mx >= px && mx < px + pw && my >= py && my < py + ph) {
                Track now = playerManager.getNowPlaying();
                if (now != null && now.getDurationSeconds() > 0) {
                    float ratio = (float) (mx - px) / (float) pw;
                    long target = (long) (ratio * now.getDurationSeconds());
                    playerManager.seekTo(target);
                    setStatus(Texts.tr("custommusic.status.seek", formatTime(target)));
                }
                return true;
            }
        }

        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double delta) {
        // Tree
        if (mx >= MARGIN && mx < MARGIN + leftPanelW && my >= treeY && my < treeY + treeH) {
            treeScroll -= (int) delta;
            return true;
        }
        // Table
        if (mx >= centerX && mx < centerX + centerW && my >= tableY && my < tableY + tableH) {
            tableScroll -= (int) delta;
            return true;
        }
        // Queue
        if (mx >= this.width - MARGIN - rightPanelW && mx < this.width - MARGIN && my >= rightY && my < rightY + queueH) {
            queueScroll -= (int) delta;
            return true;
        }
        return super.mouseScrolled(mx, my, scrollX, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
            if (searchBox != null && searchBox.isFocused() && !searchBox.getValue().isEmpty()) {
                searchBox.setValue("");
                refreshDisplayedTracks();
                return true;
            } else if (searchBox != null && searchBox.isFocused()) {
                this.setFocused(null);
                return true;
            }
        }
        if (searchBox != null && searchBox.isFocused()) return super.keyPressed(keyCode, scanCode, modifiers);
        switch (keyCode) {
            case org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE -> { togglePlayPause(); return true; }
            case org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT -> { nextTrack(); return true; }
            case org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT -> { prevTrack(); return true; }
            case org.lwjgl.glfw.GLFW.GLFW_KEY_UP -> { tableScroll = Math.max(0, tableScroll - 1); return true; }
            case org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN -> { tableScroll = Math.min(Math.max(0, displayedTracks.size() - 1), tableScroll + 1); return true; }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    // ==================== Listener ====================

    private void updateButtons() {
        if (playPauseButton != null) {
            playPauseButton.setMessage(Component.literal(playerManager.isPlaying() && !playerManager.isPaused() ? "||" : ">"));
        }
        if (modeButton != null) {
            modeButton.setMessage(Component.translatable(playlistManager.getPlayMode().getLangKey()));
        }
    }

    private void setStatus(String msg) { statusMessage = msg; statusMessageTime = System.currentTimeMillis(); }

    @Override public void onTrackStarted(Track track) {
        Minecraft.getInstance().execute(() -> { updateButtons(); });
    }
    @Override public void onTrackFinished(Track track) {
        Minecraft.getInstance().execute(this::updateButtons);
    }
    @Override public void onError(Track track, String error) {
        Minecraft.getInstance().execute(() -> setStatus(Texts.tr("custommusic.status.error", error)));
    }
    @Override public void onPaused(Track track) {
        Minecraft.getInstance().execute(() -> { setStatus(Texts.tr("custommusic.status.paused")); updateButtons(); });
    }
    @Override public void onResumed(Track track) {
        Minecraft.getInstance().execute(() -> { setStatus(Texts.tr("custommusic.status.resumed")); updateButtons(); });
    }
    @Override
    public void onLibraryUpdated() {
        if (Minecraft.getInstance().screen == this) {
            Minecraft.getInstance().execute(() -> {
                buildTree();
                refreshDisplayedTracks();
                if (displayedTracks.isEmpty()) {
                    setStatus(Texts.tr("custommusic.status.library_empty"));
                } else {
                    setStatus(Texts.tr("custommusic.status.library_updated", library.getAllTracks().size()));
                }
            });
        }
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { playerManager.setListener(null); library.removeListener(this); super.onClose(); }
}
