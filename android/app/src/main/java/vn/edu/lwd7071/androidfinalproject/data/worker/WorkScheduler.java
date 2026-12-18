package vn.edu.lwd7071.androidfinalproject.data.worker;

import android.content.Context;
import androidx.work.BackoffPolicy;
import androidx.work.Constraints;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import java.util.concurrent.TimeUnit;

public final class WorkScheduler implements OutboxQueue {
    private final WorkManager work;

    public WorkScheduler(Context context) {
        work = WorkManager.getInstance(context);
    }

    @Override public void enqueue(String uid, String clientId) {
        enqueue(uid, clientId, clientId);
    }

    @Override public void enqueue(String uid, String conversationId, String clientId) {
        String queue = queue(uid, conversationId);
        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(SendMessageWorker.class)
                .setInputData(new Data.Builder().putString("uid", uid).putString("clientId", clientId).build())
                .setConstraints(new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
                .addTag(ownerTag(uid))
                .addTag(queue)
                .build();
        work.enqueueUniqueWork(queue, ExistingWorkPolicy.APPEND_OR_REPLACE, request);
    }

    @Override public void cancel(String uid) {
        work.cancelAllWorkByTag(ownerTag(uid));
    }

    private static String ownerTag(String uid) {
        return "send-messages:" + uid;
    }

    private static String queue(String uid, String conversationId) {
        return ownerTag(uid) + ":" + conversationId;
    }
}
