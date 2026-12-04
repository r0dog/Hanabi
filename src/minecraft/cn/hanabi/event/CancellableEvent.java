package cn.hanabi.event;

/** An event whose publisher can honor cancellation after synchronous dispatch. */
public abstract class CancellableEvent {
    private boolean cancelled;

    public final void cancel() {
        cancelled = true;
    }

    public final boolean isCancelled() {
        return cancelled;
    }
}
