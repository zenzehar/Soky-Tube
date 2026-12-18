package com.liskovsoft.smartyoutubetv2.tv.ui.signin;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.liskovsoft.smartyoutubetv2.tv.ui.common.MobileAppearance;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.SignInPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.SignInView;
import com.liskovsoft.smartyoutubetv2.common.utils.Utils;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.ui.common.MobileUi;

/**
 * Phone-first browser-assisted sign-in. The underlying account provider
 * offers device-code activation (NOT native Credential Manager tokens).
 * The phone can open activation directly; a QR code is optional only for
 * signing in from a different device. Retains the existing token polling,
 * success and account-selection presenter, so the TV flow is unaffected.
 */
public final class MobileSignInFragment extends Fragment implements SignInView {
    private SignInPresenter presenter;
    private FrameLayout root;
    private TextView status, openBrowser, code;
    private String signInLink, userCode;

    private int dp(float number) { return MobileUi.dp(requireContext(), number); }

    private GradientDrawable surface(int colour, float radius) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(colour);
        background.setCornerRadius(dp(radius));
        return background;
    }

    private TextView text(String value, int sizeSp, int colour, boolean bold) {
        TextView view = new TextView(requireContext());
        view.setText(value);
        view.setTextColor(colour);
        view.setTextSize(sizeSp);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    @Override public void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        presenter = SignInPresenter.instance(requireContext());
        presenter.setView(this);
    }

    @Nullable @Override public View onCreateView(@NonNull LayoutInflater inflater,
            @Nullable ViewGroup parent, @Nullable Bundle state) {
        Context context = requireContext();
        root = new FrameLayout(context);
        root.setBackgroundColor(MobileAppearance.background(context));
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(20), dp(8), dp(20), dp(30));
        scroll.addView(column, new ScrollView.LayoutParams(-1, -2));

        LinearLayout toolbar = new LinearLayout(context);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        column.addView(toolbar, new LinearLayout.LayoutParams(-1, dp(58)));
        TextView back = text("‹", 34, MobileAppearance.ink(context), false);
        back.setGravity(Gravity.CENTER);
        back.setContentDescription("Close sign-in");
        toolbar.addView(back, new LinearLayout.LayoutParams(dp(52), dp(52)));
        back.setOnClickListener(v -> close());
        TextView title = text("Link YouTube", 21, MobileAppearance.ink(context), true);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, -2, 1f);
        titleParams.leftMargin = dp(10);
        toolbar.addView(title, titleParams);

        TextView heading = text("Continue with your Google account", 25,
                MobileAppearance.ink(context), true);
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(-1, -2);
        headingParams.topMargin = dp(30);
        column.addView(heading, headingParams);

        TextView lead = text("Use the secure sign-in page in your phone's browser. "
                + "Soky Tube never asks for your Google password.", 15,
                MobileAppearance.muted(context), false);
        LinearLayout.LayoutParams leadParams = new LinearLayout.LayoutParams(-1, -2);
        leadParams.topMargin = dp(12);
        column.addView(lead, leadParams);

        openBrowser = text("Continue with Google",17,Color.WHITE,true);
        openBrowser.setBackground(surface(0xFF087B73,28));
        openBrowser.setGravity(Gravity.CENTER);
        openBrowser.setEnabled(false);
        openBrowser.setAlpha(.5f);
        LinearLayout.LayoutParams action = new LinearLayout.LayoutParams(-1,dp(56));
        action.topMargin = dp(26);
        column.addView(openBrowser,action);
        status = text("Preparing secure sign-in…",14,MobileAppearance.muted(context),false);
        status.setPadding(0,dp(18),0,dp(12));
        column.addView(status);
        code = text("Show a verification code",15,MobileAppearance.accent(context),true);
        code.setGravity(Gravity.CENTER);
        code.setVisibility(View.GONE);
        column.addView(code,new LinearLayout.LayoutParams(-1,dp(52)));
        code.setOnClickListener(v -> {
            code.setText(userCode + "   ·   Copy");
            code.setOnClickListener(w -> copyCode());
        });
        openBrowser.setOnClickListener(v -> {
            if (TextUtils.isEmpty(signInLink)) return;
            status.setText("Approve access on the Google or YouTube page, then return here.");
            try {
                android.content.Intent browser = new android.content.Intent(android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse(signInLink)).addCategory(android.content.Intent.CATEGORY_BROWSABLE);
                browser.setSelector(android.content.Intent.makeMainSelectorActivity(
                        android.content.Intent.ACTION_MAIN,android.content.Intent.CATEGORY_APP_BROWSER));
                startActivity(browser);
            } catch (android.content.ActivityNotFoundException | SecurityException unavailable) {
                status.setText("Could not open sign-in. Check your default browser.");
            }
        });
        return root;
    }

    private void copyCode() {
        if (TextUtils.isEmpty(userCode)) return;
        ClipboardManager clipboard = (ClipboardManager)
                requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) return;
        clipboard.setPrimaryClip(ClipData.newPlainText("Soky Tube verification code", userCode));
        Toast.makeText(requireContext(), "Verification code copied", Toast.LENGTH_SHORT).show();
    }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        super.onViewCreated(view, state);
        presenter.onViewInitialized();
    }

    @Override public void showCode(String value, String url) {
        showCode(value, url, null);
    }

    @Override public void showCode(String value, String url, String fullUrl) {
        if (!isAdded() || code == null) return;
        root.post(() -> {
            if (!isAdded() || code == null) return;
            if (TextUtils.isEmpty(url) || TextUtils.isEmpty(value)) {
                status.setText("Sign-in unavailable. Close and try again.");
                openBrowser.setEnabled(false);
                code.setVisibility(View.GONE);
                return;
            }
            userCode = value;
            boolean manual = TextUtils.isEmpty(fullUrl);
            signInLink = manual ? url : fullUrl;
            openBrowser.setEnabled(true);
            openBrowser.setAlpha(1f);
            status.setText(manual ? "Use your verification code if prompted." :
                    "Choose an account on your phone and approve access.");
            code.setVisibility(View.VISIBLE);
            if (manual) code.performClick();
        });
    }

    @Override public void close() {
        if (getActivity() != null) getActivity().finish();
    }

    @Override public void onDestroy() {
        if (presenter != null) presenter.onViewDestroyed();
        super.onDestroy();
    }
}
