package cn.hanabi.ui;

interface SettingsPage {
    void draw(GuiSpace space, int x, int y, int mx, int my);
    void click(int mx, int my, int button);
    default void move(int mx, int my) {}
    default void release() {}
    default void scroll(int delta) {}
    default boolean key(char ch, int code) {
        return false;
    }
}
