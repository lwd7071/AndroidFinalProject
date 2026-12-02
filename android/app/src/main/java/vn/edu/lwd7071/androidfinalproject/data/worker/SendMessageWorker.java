package vn.edu.lwd7071.androidfinalproject.data.worker;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import vn.edu.lwd7071.androidfinalproject.ChatApplication;

public final class SendMessageWorker extends Worker {
    public SendMessageWorker(@NonNull Context context, @NonNull WorkerParameters parameters) {
        super(context, parameters);
    }

    @NonNull @Override public Result doWork() {
        String uid = getInputData().getString("uid");
        String clientId = getInputData().getString("clientId");
        if (uid == null || clientId == null) return Result.success();
        var container = ((ChatApplication) getApplicationContext()).container();
        if (!container.isFirebaseConfigured() || container.chat() == null) return Result.success();
        return container.chat().deliver(uid, clientId) ? Result.retry() : Result.success();
    }
}
