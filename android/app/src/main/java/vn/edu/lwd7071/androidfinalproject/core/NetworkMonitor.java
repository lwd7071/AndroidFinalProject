package vn.edu.lwd7071.androidfinalproject.core;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import androidx.annotation.NonNull;

public final class NetworkMonitor {
    public NetworkMonitor(Context context, Runnable reconnected) {
        ConnectivityManager manager = context.getSystemService(ConnectivityManager.class);
        if (manager == null) return;
        manager.registerDefaultNetworkCallback(new ConnectivityManager.NetworkCallback() {
            private Network online;

            @Override public void onCapabilitiesChanged(@NonNull Network network, @NonNull NetworkCapabilities caps) {
                boolean validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
                if (validated && !network.equals(online)) {
                    online = network;
                    reconnected.run();
                } else if (!validated && network.equals(online)) online = null;
            }

            @Override public void onLost(@NonNull Network network) {
                if (network.equals(online)) online = null;
            }
        });
    }
}
