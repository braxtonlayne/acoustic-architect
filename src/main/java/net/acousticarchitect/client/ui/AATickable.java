package net.acousticarchitect.client.ui;

/** A widget that wants the client tick (cursor blink, press-and-hold repeat). {@link AAScreen} drives it. */
public interface AATickable {
    void aaTick();
}
