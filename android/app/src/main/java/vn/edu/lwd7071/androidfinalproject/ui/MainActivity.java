package vn.edu.lwd7071.androidfinalproject.ui;

import android.os.Bundle;
import android.content.Intent;
import android.content.res.Configuration;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.navigation.NavController;
import androidx.navigation.NavOptions;
import androidx.navigation.fragment.NavHostFragment;
import androidx.navigation.ui.AppBarConfiguration;
import androidx.navigation.ui.NavigationUI;

import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.databinding.ActivityMainBinding;

public final class MainActivity extends AppCompatActivity {
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        var host = (NavHostFragment) getSupportFragmentManager().findFragmentById(R.id.nav_host);
        if (host != null) host.getNavController().handleDeepLink(intent);
    }

    @Override protected void onStart() {
        super.onStart();
        var chat = ((ChatApplication) getApplication()).container().chat();
        if (chat != null && chat.hasSession()) chat.syncAll(null);
    }
    private static void reset(NavController nav, int destination) {
        nav.navigate(destination, null, new NavOptions.Builder()
                .setPopUpTo(R.id.main_nav, true).build());
    }
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        AppCompatDelegate.setDefaultNightMode(getSharedPreferences("appearance", MODE_PRIVATE)
                .getInt("theme", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM));
        super.onCreate(savedInstanceState);
        ActivityMainBinding binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        boolean night = (getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat systemBars = new WindowInsetsControllerCompat(
                getWindow(), binding.getRoot());
        systemBars.setAppearanceLightStatusBars(!night);
        systemBars.setAppearanceLightNavigationBars(!night);
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (view, windowInsets) -> {
            Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            int bottom = Math.max(bars.bottom, windowInsets.getInsets(WindowInsetsCompat.Type.ime()).bottom);
            view.setPadding(bars.left, bars.top, bars.right, bottom);
            // The root owns these insets; child Material views would apply the bottom inset again.
            return WindowInsetsCompat.CONSUMED;
        });

        NavHostFragment host = (NavHostFragment) getSupportFragmentManager()
                .findFragmentById(R.id.nav_host);
        if (host == null) throw new IllegalStateException("Navigation host is missing");
        NavController navigation = host.getNavController();
        NavigationUI.setupWithNavController(binding.toolbar, navigation,
                new AppBarConfiguration.Builder(R.id.inboxFragment, R.id.contactsFragment,
                        R.id.profileFragment, R.id.sessionFragment, R.id.loginFragment, R.id.completeProfileFragment).build());
        NavigationUI.setupWithNavController(binding.bottomNavigation, navigation);
        // The graph starts at the session check, which is removed from the authenticated stack.
        binding.bottomNavigation.setOnItemSelectedListener(item -> {
            if (navigation.getCurrentDestination().getId() != item.getItemId()) {
                navigation.navigate(item.getItemId(), null, new NavOptions.Builder()
                        .setLaunchSingleTop(true).setPopUpTo(R.id.inboxFragment, false).build());
            }
            return true;
        });
        navigation.addOnDestinationChangedListener((controller, destination, arguments) ->
                binding.bottomNavigation.setVisibility(
                        destination.getId() == R.id.inboxFragment
                                || destination.getId() == R.id.contactsFragment
                                || destination.getId() == R.id.profileFragment
                                ? View.VISIBLE : View.GONE));
        if (BuildConfig.DEMO_INBOX) {
            if (navigation.getCurrentDestination().getId() == R.id.sessionFragment) reset(navigation, R.id.inboxFragment);
            return;
        }
        var container = ((ChatApplication) getApplication()).container();
        if (!container.isFirebaseConfigured()) return;
        container.accounts().observeSession().observe(this, state -> {
            int current = navigation.getCurrentDestination().getId();
            if (current == R.id.messageNotificationFragment) return;
            boolean signedOut = current == R.id.loginFragment || current == R.id.registerFragment;
            boolean gate = current == R.id.sessionFragment;
            boolean incomplete = current == R.id.completeProfileFragment;
            switch (state) {
                case CHECKING_PROFILE -> { if (!gate) reset(navigation, R.id.sessionFragment); }
                case SIGNED_OUT -> { if (!signedOut) reset(navigation, R.id.loginFragment); }
                case NEEDS_PROFILE -> { if (!incomplete) reset(navigation, R.id.completeProfileFragment); }
                case READY -> { if (signedOut || gate || incomplete) reset(navigation, R.id.inboxFragment); }
            }
        });
    }
}
