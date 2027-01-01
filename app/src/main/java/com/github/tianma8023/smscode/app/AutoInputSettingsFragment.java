package com.github.tianma8023.smscode.app;

import android.content.Context;
import android.os.Bundle;
import android.text.TextUtils;

import com.afollestad.materialdialogs.MaterialDialog;
import com.github.tianma8023.smscode.R;
import com.github.tianma8023.smscode.app.base.BasePreferenceFragment;
import com.github.tianma8023.smscode.service.accessibility.SmsCodeAutoInputService;
import com.github.tianma8023.smscode.utils.AccessibilityUtils;
import com.github.tianma8023.smscode.utils.SPUtils;

import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.SwitchPreference;

import static com.github.tianma8023.smscode.constant.PrefConst.ACCESSIBILITY_SERVICE;
import static com.github.tianma8023.smscode.constant.PrefConst.ENABLE_AUTO_INPUT_CODE;
import static com.github.tianma8023.smscode.constant.PrefConst.FOCUS_MODE;

public class AutoInputSettingsFragment extends BasePreferenceFragment implements Preference.OnPreferenceChangeListener {

    private Context mContext;

    private Preference mAccessibilityPref;

    private Preference mRememberedInputsPref;

    private String mFocusMode;

    @Override
    public void onAttach(Context context) {
        super.onAttach(context);
        mContext = context;
    }

    @Override
    public void onCreatePreferences(Bundle bundle, String s) {
        addPreferencesFromResource(R.xml.settings_auto_input_code);

        SwitchPreference autoInputEnablePref = findPreference(ENABLE_AUTO_INPUT_CODE);
        autoInputEnablePref.setOnPreferenceChangeListener(this);

        mAccessibilityPref = findPreference(ACCESSIBILITY_SERVICE);
        mAccessibilityPref.setOnPreferenceClickListener(preference -> {
            AccessibilityUtils.gotoAccessibility(mContext);
            return true;
        });

        mRememberedInputsPref = findPreference(getString(R.string.pref_remembered_inputs_entry));
        mRememberedInputsPref.setOnPreferenceClickListener(preference -> {
            showClearRememberedInputsDialog();
            return true;
        });

        ListPreference focusModePref = findPreference(FOCUS_MODE);
        focusModePref.setOnPreferenceChangeListener(this);
        mFocusMode = focusModePref.getValue();

        refreshFocusModePreference(focusModePref, focusModePref.getValue());
    }

    @Override
    public void onResume() {
        super.onResume();
        // 从系统设置返回时更新状态
        refreshAccessibilityPreference();
        refreshRememberedInputsPreference();
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        String key = preference.getKey();
        switch (key) {
            case ENABLE_AUTO_INPUT_CODE:
                if ((Boolean) newValue) {
                    showAccessibilityPrompt();
                }
                break;
            case FOCUS_MODE: {
                if (!newValue.equals(mFocusMode)) {
                    mFocusMode = (String) newValue;
                    refreshFocusModePreference((ListPreference) preference, mFocusMode);
                    break;
                }
            }
            default:
                return false;
        }
        return true;
    }

    private void showClearRememberedInputsDialog() {
        if (SPUtils.getRememberedInputs(mContext).isEmpty()) {
            return;
        }
        new MaterialDialog.Builder(mContext)
                .title(R.string.pref_remembered_inputs_title)
                .content(R.string.clear_remembered_inputs_prompt)
                .negativeText(R.string.cancel)
                .positiveText(R.string.confirm)
                .onPositive((dialog, which) -> {
                    SPUtils.clearRememberedInputs(mContext);
                    refreshRememberedInputsPreference();
                })
                .show();
    }

    private void refreshRememberedInputsPreference() {
        int count = SPUtils.getRememberedInputs(mContext).size();
        mRememberedInputsPref.setSummary(count == 0 ? getString(R.string.pref_remembered_inputs_none)
                : getString(R.string.pref_remembered_inputs_summary, count));
    }

    private void showAccessibilityPrompt() {
        if (!isAccessibilityEnabled()) {
            new MaterialDialog.Builder(mContext)
                    .title(R.string.open_auto_input_accessibility)
                    .content(R.string.open_auto_input_accessibility_prompt)
                    .positiveText(R.string.go_to_open)
                    .onPositive((dialog, which) -> AccessibilityUtils.gotoAccessibility(mContext))
                    .show();
        }
    }

    private boolean isAccessibilityEnabled() {
        return AccessibilityUtils.checkAccessibilityEnabled(mContext,
                AccessibilityUtils.getServiceId(SmsCodeAutoInputService.class));
    }

    private void refreshAccessibilityPreference() {
        mAccessibilityPref.setSummary(isAccessibilityEnabled()
                ? R.string.pref_accessibility_enabled : R.string.pref_accessibility_disabled);
    }

    private void refreshFocusModePreference(ListPreference focusModePref, String newValue) {
        if (TextUtils.isEmpty(newValue))
            return;
        CharSequence[] entries = focusModePref.getEntries();
        int index = focusModePref.findIndexOfValue(newValue);
        try {
            focusModePref.setSummary(entries[index]);
        } catch (Exception e) {
            //ignore
        }
    }

}
