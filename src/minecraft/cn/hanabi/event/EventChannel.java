package cn.hanabi.event;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * A typed, synchronous event channel. Dispatch runs on the publisher's thread.
 * Subscription changes affect subsequent posts, including nested posts.
 * Listener exceptions propagate to the publisher.
 */
public final class EventChannel<E> {
    public enum Priority {
        HIGHEST, HIGH, NORMAL, LOW, LOWEST
    }

    @FunctionalInterface
    public interface Subscription extends AutoCloseable {
        /** Unsubscribes this registration. Repeated calls have no effect. */
        @Override
        void close();
    }

    // Writers replace the list under the channel lock. Readers never need the lock.
    private volatile List<Listener<E>> listeners = Collections.emptyList();

    public Subscription subscribe(Consumer<? super E> callback) {
        return subscribe(Priority.NORMAL, false, callback);
    }

    /** Higher priorities run first. Equal priorities run in registration order. */
    public Subscription subscribe(Priority priority, boolean receiveCancelled, Consumer<? super E> callback) {
        Objects.requireNonNull(priority, "priority");
        Objects.requireNonNull(callback, "callback");
        Listener<E> listener = new Listener<>(priority, receiveCancelled, callback);
        add(listener);
        return () -> remove(listener);
    }

    public boolean hasListeners() {
        return !listeners.isEmpty();
    }

    public E post(E event) {
        Objects.requireNonNull(event, "event");
        List<Listener<E>> snapshot = listeners;
        CancellableEvent cancellable = event instanceof CancellableEvent ? (CancellableEvent) event : null;
        for (int i = 0, size = snapshot.size(); i < size; i++) {
            Listener<E> listener = snapshot.get(i);
            if (cancellable == null || !cancellable.isCancelled() || listener.receiveCancelled) {
                listener.callback.accept(event);
            }
        }
        return event;
    }

    private synchronized void add(Listener<E> listener) {
        List<Listener<E>> updated = new ArrayList<>(listeners.size() + 1);
        int index = 0;
        while (index < listeners.size() && listeners.get(index).priority.compareTo(listener.priority) <= 0) {
            updated.add(listeners.get(index++));
        }
        updated.add(listener);
        while (index < listeners.size()) {
            updated.add(listeners.get(index++));
        }
        listeners = updated;
    }

    private synchronized void remove(Listener<E> listener) {
        int index = listeners.indexOf(listener);
        if (index < 0) {
            return;
        }
        if (listeners.size() == 1) {
            listeners = Collections.emptyList();
            return;
        }
        List<Listener<E>> updated = new ArrayList<>(listeners);
        updated.remove(index);
        listeners = updated;
    }

    private static final class Listener<E> {
        private final Priority priority;
        private final boolean receiveCancelled;
        private final Consumer<? super E> callback;

        private Listener(Priority priority, boolean receiveCancelled, Consumer<? super E> callback) {
            this.priority = priority;
            this.receiveCancelled = receiveCancelled;
            this.callback = callback;
        }
    }
}
