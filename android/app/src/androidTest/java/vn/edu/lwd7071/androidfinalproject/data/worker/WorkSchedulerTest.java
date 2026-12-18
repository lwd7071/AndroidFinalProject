package vn.edu.lwd7071.androidfinalproject.data.worker;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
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
import static org.junit.Assert.assertNull;

@RunWith(AndroidJUnit4.class)
public final class WorkSchedulerTest {
    @Test public void differentRoomsHaveIndependentWorkChains() throws Exception {
        org.junit.Assume.assumeTrue(android.os.Build.FINGERPRINT.contains("emu"));
        var context = ApplicationProvider.getApplicationContext();
        var scheduler = new WorkScheduler(context);
        var manager = WorkManager.getInstance(context);
        String uid = "scheduler-test-" + UUID.randomUUID();
        String firstRoom = "first-room";
        String secondRoom = "second-room";
        String airplaneBefore = shell("settings get global airplane_mode_on");
        String wifiBefore = shell("settings get global wifi_on");
        try {
            shell("cmd connectivity airplane-mode enable");
            shell("svc wifi disable");
            var connectivity = context.getSystemService(android.net.ConnectivityManager.class);
            long offlineDeadline = android.os.SystemClock.elapsedRealtime() + 5_000;
            while (connectivity.getActiveNetwork() != null
                    && android.os.SystemClock.elapsedRealtime() < offlineDeadline) {
                android.os.SystemClock.sleep(50);
            }
            assertNull(connectivity.getActiveNetwork());
            scheduler.enqueue(uid, firstRoom, UUID.randomUUID().toString());
            scheduler.enqueue(uid, secondRoom, UUID.randomUUID().toString());
            List<WorkInfo> first = awaitWork(manager, "send-messages:" + uid + ":" + firstRoom);
            List<WorkInfo> second = awaitWork(manager, "send-messages:" + uid + ":" + secondRoom);
            assertEquals(1, first.size());
            assertEquals(1, second.size());
            assertNotEquals(first.get(0).getId(), second.get(0).getId());
            assertNotEquals(WorkInfo.State.BLOCKED, second.get(0).getState());
            assertTrue(first.get(0).getTags().contains("send-messages:" + uid));
            assertTrue(second.get(0).getTags().contains("send-messages:" + uid));
            assertTrue(first.get(0).getTags().contains("send-messages:" + uid + ":" + firstRoom));
            assertTrue(second.get(0).getTags().contains("send-messages:" + uid + ":" + secondRoom));
        } finally {
            scheduler.cancel(uid);
            shell("cmd connectivity airplane-mode " + ("1".equals(airplaneBefore) ? "enable" : "disable"));
            shell("svc wifi " + ("1".equals(wifiBefore) ? "enable" : "disable"));
        }
    }

    private static String shell(String command) throws Exception {
        try (var input = new android.os.ParcelFileDescriptor.AutoCloseInputStream(
                InstrumentationRegistry.getInstrumentation().getUiAutomation().executeShellCommand(command));
             var output = new java.io.ByteArrayOutputStream()) {
            byte[] buffer = new byte[1024];
            for (int count; (count = input.read(buffer)) != -1;) output.write(buffer, 0, count);
            return output.toString(java.nio.charset.StandardCharsets.UTF_8).trim();
        }
    }

    private static List<WorkInfo> awaitWork(WorkManager manager, String name) throws Exception {
        long deadline = android.os.SystemClock.elapsedRealtime() + 10_000;
        while (true) {
            List<WorkInfo> work = manager.getWorkInfosByTag(name).get(10, TimeUnit.SECONDS);
            if (!work.isEmpty()) return work;
            if (android.os.SystemClock.elapsedRealtime() >= deadline) return work;
            android.os.SystemClock.sleep(25);
        }
    }
}
