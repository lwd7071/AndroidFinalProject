package vn.edu.lwd7071.androidfinalproject.ui;

import android.animation.ValueAnimator;
import android.os.Bundle;
import android.content.Intent;
import android.content.res.Configuration;
import android.view.View;
import android.util.TypedValue;

import androidx.constraintlayout.widget.ConstraintLayout;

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
        updateInboxAction();
        var bar = binding.bottomNavigation;
        if (navigationAnimator != null) navigationAnimator.cancel();
        View root = binding.getRoot();
        TypedValue percent = new TypedValue();
        getResources().getValue(R.dimen.floating_nav_width_fraction, percent, true);
        int availableWidth = root.getWidth() - root.getPaddingLeft() - root.getPaddingRight();
        int expandedWidth = Math.round(availableWidth * percent.getFloat());
        int compactWidth = getResources().getDimensionPixelSize(R.dimen.floating_nav_compact_width);
        int targetWidth = compact ? Math.min(compactWidth, expandedWidth) : expandedWidth;
        if (expandedWidth <= 0) return;
        if (compact) bar.setLabelVisibilityMode(NavigationBarView.LABEL_VISIBILITY_UNLABELED);
        int startWidth = bar.getWidth();
        if (!ValueAnimator.areAnimatorsEnabled() || startWidth == 0) {
            setNavigationWidth(compact ? targetWidth : 0);
            if (!compact) bar.setLabelVisibilityMode(NavigationBarView.LABEL_VISIBILITY_LABELED);
            return;
        }
        navigationAnimator = ValueAnimator.ofInt(startWidth, targetWidth);
        navigationAnimator.setDuration(180);
        navigationAnimator.addUpdateListener(animator -> setNavigationWidth((int) animator.getAnimatedValue()));
        navigationAnimator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (!compactNavigation) {
                    setNavigationWidth(0);
                    bar.setLabelVisibilityMode(NavigationBarView.LABEL_VISIBILITY_LABELED);
                }
            }
        });
        navigationAnimator.start();
    }

    private void setNavigationWidth(int width) {
        ConstraintLayout.LayoutParams params = (ConstraintLayout.LayoutParams) binding.bottomNavigation.getLayoutParams();
        params.width = width;
        binding.bottomNavigation.setLayoutParams(params);
    }

    private void updateBottomNavigation(ActivityMainBinding binding) {
        boolean topLevel = currentDestinationId == R.id.inboxFragment
                || currentDestinationId == R.id.contactsFragment
                || currentDestinationId == R.id.profileFragment;
        boolean visible = topLevel && (!floatingNavigation || !keyboardVisible);
        binding.bottomNavigation.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (floatingNavigation) {
            // Inbox and Profile own their scroll padding. Contacts keeps its content above the pill.
            int clearance = visible && currentDestinationId == R.id.contactsFragment
                    ? getResources().getDimensionPixelSize(R.dimen.floating_nav_clearance) : 0;
            var host = (ConstraintLayout.LayoutParams) binding.navHost.getLayoutParams();
            if (host.bottomMargin != clearance) {
                host.bottomMargin = clearance;
                binding.navHost.setLayoutParams(host);
            }
            if (currentDestinationId == R.id.inboxFragment) updateInboxAction();
        }
    }

    private void updateInboxAction() {
        View action = findViewById(R.id.inbox_new_message);
        if (action != null) {
            boolean hidden = compactNavigation || keyboardVisible
                    || getResources().getConfiguration().screenHeightDp < 500;
            action.setVisibility(hidden ? View.GONE : View.VISIBLE);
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
        var container = ((ChatApplication) getApplication()).container();
        var chat = container.chat();
        if (chat != null && chat.hasSession()) chat.syncAll(null);
        var presence = container.presence();
        if (presence != null) presence.setOnline(true);
    }

    @Override protected void onStop() {
        var presence = ((ChatApplication) getApplication()).container().presence();
        if (presence != null) presence.setOnline(false);
        super.onStop();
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
        binding.bottomNavigation.setClipToOutline(true);
        floatingNavigation = binding.getRoot() instanceof ConstraintLayout;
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
                setNavigationWidth(0);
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
