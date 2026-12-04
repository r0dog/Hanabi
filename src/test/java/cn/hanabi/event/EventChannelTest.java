package cn.hanabi.event;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

import static cn.hanabi.event.EventChannel.Priority.*;
import static org.junit.Assert.*;

public class EventChannelTest {
    @Test
    public void dispatchesByPriorityAndThenRegistrationOrder() {
        EventChannel<String> channel = new EventChannel<>();
        List<String> calls = new ArrayList<>();
        channel.subscribe(LOW, false, event -> calls.add("low"));
        channel.subscribe(event -> calls.add("first " + event));
        channel.subscribe(HIGHEST, false, event -> calls.add("highest"));
        channel.subscribe(event -> calls.add("second " + event));
        channel.subscribe(HIGH, false, event -> calls.add("high"));
        channel.subscribe(LOWEST, false, event -> calls.add("lowest"));

        channel.post("tick");

        assertEquals(Arrays.asList("highest", "high", "first tick", "second tick", "low", "lowest"), calls);
    }

    @Test
    public void cancelledEventsOnlyReachOptedInListeners() {
        EventChannel<CancellableEvent> channel = new EventChannel<>();
        List<String> calls = new ArrayList<>();
        channel.subscribe(HIGH, false, CancellableEvent::cancel);
        channel.subscribe(event -> fail("ordinary listener received a cancelled event"));
        channel.subscribe(LOW, true, event -> {
            assertTrue(event.isCancelled());
            calls.add("cancelled");
        });

        CancellableEvent event = new CancellableEvent() {};
        channel.post(event);

        assertTrue(event.isCancelled());
        assertEquals(Arrays.asList("cancelled"), calls);
    }

    @Test
    public void mutationsAffectTheNextPostWithoutChangingTheCurrentSnapshot() {
        EventChannel<String> channel = new EventChannel<>();
        List<String> calls = new ArrayList<>();
        EventChannel.Subscription original = channel.subscribe(event -> calls.add("original " + event));
        channel.subscribe(HIGH, false, event -> {
            if ("outer".equals(event)) {
                original.close();
                original.close();
                channel.subscribe(nested -> calls.add("replacement " + nested));
                channel.post("nested");
            }
        });

        channel.post("outer");
        channel.post("later");

        assertEquals(Arrays.asList("replacement nested", "original outer", "replacement later"), calls);
    }

    @Test
    public void registrationsAreIndependentAndCanAllBeClosed() {
        EventChannel<Object> channel = new EventChannel<>();
        List<Object> calls = new ArrayList<>();
        Object event = new Object();
        assertFalse(channel.hasListeners());
        EventChannel.Subscription first = channel.subscribe(calls::add);
        EventChannel.Subscription second = channel.subscribe(calls::add);
        first.close();

        assertTrue(channel.hasListeners());
        channel.post(event);
        second.close();
        channel.post(event);

        assertFalse(channel.hasListeners());
        assertEquals(Arrays.asList(event), calls);
    }
}
