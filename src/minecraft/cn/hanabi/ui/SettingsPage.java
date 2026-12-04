package cn.hanabi.ui;

interface SettingsPage {
    void draw(GuiSpace space, int x, int y, int width, int mx, int my);
    int bodyHeight();
    default void blur() {}
    default boolean focused() { return false; }
    default boolean wheel(int mx, int my, int delta) { return false; }
    void click(int mx, int my, int button);
    default void move(int mx, int my) {}
    default void release() {}
    default void scroll(int delta) {}
    default void smoothScroll(double delta) {}
    default boolean key(char ch, int code) {
        return false;
    }
}
