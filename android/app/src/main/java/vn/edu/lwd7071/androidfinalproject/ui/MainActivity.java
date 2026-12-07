package vn.edu.lwd7071.androidfinalproject.ui;

import android.animation.ValueAnimator;
import android.os.Bundle;
import android.content.Intent;
import android.content.res.Configuration;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.view.ViewGroup;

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
import com.google.android.material.navigation.NavigationBarView;

import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.databinding.ActivityMainBinding;

public final class MainActivity extends AppCompatActivity {
    private ActivityMainBinding binding;
    private boolean floatingNavigation;
    private boolean keyboardVisible;
    private boolean compactNavigation;
    private int currentDestinationId;
    private ValueAnimator navigationAnimator;

    public void setInboxNavigationCompact(boolean compact) {
        if (!floatingNavigation || binding == null || currentDestinationId != R.id.inboxFragment
                || compactNavigation == compact) return;
        compactNavigation = compact;
        View newMessage = findViewById(R.id.inbox_new_message);
        if (newMessage != null) newMessage.setVisibility(compact
                || getResources().getConfiguration().screenHeightDp < 500 ? View.GONE : View.VISIBLE);
        var bar = binding.bottomNavigation;
        if (navigationAnimator != null) navigationAnimator.cancel();
        int margin = 2 * getResources().getDimensionPixelSize(R.dimen.floating_nav_side_margin);
        int expandedWidth = ((View) bar.getParent()).getWidth() - margin;
        int compactWidth = getResources().getDimensionPixelSize(R.dimen.floating_nav_compact_width);
        int targetWidth = compact ? compactWidth : expandedWidth;
        if (expandedWidth <= 0) return;
        if (compact) bar.setLabelVisibilityMode(NavigationBarView.LABEL_VISIBILITY_UNLABELED);
        int startWidth = bar.getWidth();
        if (!ValueAnimator.areAnimatorsEnabled() || startWidth == 0) {
            setNavigationWidth(targetWidth);
            if (!compact) bar.setLabelVisibilityMode(NavigationBarView.LABEL_VISIBILITY_LABELED);
            return;
        }
        navigationAnimator = ValueAnimator.ofInt(startWidth, targetWidth);
        navigationAnimator.setDuration(180);
        navigationAnimator.addUpdateListener(animator -> setNavigationWidth((int) animator.getAnimatedValue()));
        navigationAnimator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (!compactNavigation) bar.setLabelVisibilityMode(NavigationBarView.LABEL_VISIBILITY_LABELED);
            }
        });
        navigationAnimator.start();
    }

    private void setNavigationWidth(int width) {
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) binding.bottomNavigation.getLayoutParams();
        params.width = width;
        binding.bottomNavigation.setLayoutParams(params);
    }

    private void updateBottomNavigation(ActivityMainBinding binding) {
        boolean topLevel = currentDestinationId == R.id.inboxFragment
                || currentDestinationId == R.id.contactsFragment
                || currentDestinationId == R.id.profileFragment;
        boolean visible = topLevel && (!floatingNavigation || !keyboardVisible);
        binding.bottomNavigation.setVisibility(visible ? View.VISIBLE : View.GONE);
        int barClearance = getResources().getDimensionPixelSize(R.dimen.floating_nav_clearance);
        boolean shortWindow = floatingNavigation && visible
                && getResources().getConfiguration().screenHeightDp < 500;
        if (floatingNavigation) {
            // Clip the entire content column above the bar in short windows.
            View content = ((FrameLayout) binding.getRoot()).getChildAt(0);
            FrameLayout.LayoutParams column = (FrameLayout.LayoutParams) content.getLayoutParams();
            int columnClearance = shortWindow ? barClearance : 0;
            if (column.bottomMargin != columnClearance) {
                column.bottomMargin = columnClearance;
                content.setLayoutParams(column);
            }
        }
        int clearance = floatingNavigation && visible && !shortWindow
                && currentDestinationId != R.id.inboxFragment ? barClearance : 0;
        LinearLayout.LayoutParams host = (LinearLayout.LayoutParams) binding.navHost.getLayoutParams();
        if (host.bottomMargin != clearance) {
            host.bottomMargin = clearance;
            binding.navHost.setLayoutParams(host);
        }
    }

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
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        floatingNavigation = binding.getRoot() instanceof FrameLayout;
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
            keyboardVisible = windowInsets.isVisible(WindowInsetsCompat.Type.ime());
            updateBottomNavigation(binding);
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
        navigation.addOnDestinationChangedListener((controller, destination, arguments) -> {
            currentDestinationId = destination.getId();
            if (currentDestinationId != R.id.inboxFragment && compactNavigation) {
                compactNavigation = false;
                if (navigationAnimator != null) navigationAnimator.cancel();
                setNavigationWidth(ViewGroup.LayoutParams.MATCH_PARENT);
                binding.bottomNavigation.setLabelVisibilityMode(NavigationBarView.LABEL_VISIBILITY_LABELED);
            }
            updateBottomNavigation(binding);
        });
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
