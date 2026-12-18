package vn.edu.lwd7071.androidfinalproject.data.worker;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class WorkSchedulerTest {
    @Test public void differentRoomsHaveIndependentWorkChains() throws Exception {
        var context = ApplicationProvider.getApplicationContext();
        var scheduler = new WorkScheduler(context);
        var manager = WorkManager.getInstance(context);
        String uid = "scheduler-test-" + UUID.randomUUID();
        String firstRoom = "first-room";
        String secondRoom = "second-room";
        try {
            scheduler.enqueue(uid, firstRoom, UUID.randomUUID().toString());
            scheduler.enqueue(uid, secondRoom, UUID.randomUUID().toString());
            List<WorkInfo> first = manager.getWorkInfosForUniqueWork(
                    "send-messages:" + uid + ":" + firstRoom).get(10, TimeUnit.SECONDS);
            List<WorkInfo> second = manager.getWorkInfosForUniqueWork(
                    "send-messages:" + uid + ":" + secondRoom).get(10, TimeUnit.SECONDS);
            assertEquals(1, first.size());
            assertEquals(1, second.size());
            assertNotEquals(first.get(0).getId(), second.get(0).getId());
            assertNotEquals(WorkInfo.State.BLOCKED, second.get(0).getState());
            assertTrue(first.get(0).getTags().contains("send-messages:" + uid));
            assertTrue(second.get(0).getTags().contains("send-messages:" + uid));
        } finally {
            scheduler.cancel(uid);
        }
    }
}
