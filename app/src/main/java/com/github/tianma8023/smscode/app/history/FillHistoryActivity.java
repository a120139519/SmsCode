package com.github.tianma8023.smscode.app.history;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ListView;
import android.widget.TextView;

import com.afollestad.materialdialogs.MaterialDialog;
import com.github.tianma8023.smscode.R;
import com.github.tianma8023.smscode.app.base.BaseActivity;
import com.github.tianma8023.smscode.entity.FillRecord;
import com.github.tianma8023.smscode.entity.SiteProfile;
import com.github.tianma8023.smscode.utils.FillHistory;

import java.util.List;

import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBar;
import butterknife.BindView;
import butterknife.ButterKnife;

/**
 * 填入记录，或各网站和应用的设置
 */
public class FillHistoryActivity extends BaseActivity {

    private static final String EXTRA_SHOW_SITES = "show_sites";

    @BindView(R.id.toolbar)
    androidx.appcompat.widget.Toolbar mToolbar;

    @BindView(R.id.fill_history_list)
    ListView mListView;

    @BindView(R.id.fill_history_empty)
    TextView mEmptyView;

    private boolean mShowSites;

    public static void showRecords(Context context) {
        context.startActivity(new Intent(context, FillHistoryActivity.class));
    }

    public static void showSites(Context context) {
        context.startActivity(new Intent(context, FillHistoryActivity.class).putExtra(EXTRA_SHOW_SITES, true));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_fill_history);
        ButterKnife.bind(this);
        mShowSites = getIntent().getBooleanExtra(EXTRA_SHOW_SITES, false);

        setSupportActionBar(mToolbar);
        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setDisplayHomeAsUpEnabled(true);
            actionBar.setTitle(mShowSites ? R.string.fill_sites_title : R.string.fill_records_title);
        }
        mEmptyView.setText(mShowSites ? R.string.fill_sites_empty : R.string.fill_records_empty);
        mListView.setEmptyView(mEmptyView);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        if (mShowSites) {
            List<SiteProfile> sites = FillHistory.getSites(this);
            mListView.setAdapter(new TwoLineAdapter<SiteProfile>(this, sites) {
                @Override
                String getTitle(SiteProfile site) {
                    return getPlace(site.packageName, site.site);
                }

                @Override
                String getSummary(SiteProfile site) {
                    String action = getResources().getStringArray(R.array.fill_site_actions)[site.action.ordinal()];
                    return site.getLearned().isEmpty() ? action
                            : action + "\n" + getString(R.string.fill_site_learned, site.getLearned().size());
                }
            });
            mListView.setOnItemClickListener((parent, view, position, id) -> showSiteDialog(sites.get(position)));
        } else {
            List<FillRecord> records = FillHistory.getRecords(this);
            mListView.setAdapter(new TwoLineAdapter<FillRecord>(this, records) {
                @Override
                String getTitle(FillRecord record) {
                    return getString(getResultText(record.result));
                }

                @Override
                String getSummary(FillRecord record) {
                    String summary = DateUtils.formatDateTime(FillHistoryActivity.this, record.time,
                            DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_NUMERIC_DATE)
                            + "  " + getString(record.fromEmail ? R.string.fill_source_email : R.string.fill_source_sms);
                    return record.packageName.isEmpty() ? summary
                            : summary + "\n" + getPlace(record.packageName, record.site);
                }
            });
            mListView.setOnItemClickListener((parent, view, position, id) -> showRecordDialog(records.get(position)));
        }
    }

    private void showRecordDialog(FillRecord record) {
        MaterialDialog.Builder builder = new MaterialDialog.Builder(this)
                .title(getResultText(record.result))
                .content(getResultHelp(record.result))
                .positiveText(R.string.confirm);
        if (!record.packageName.isEmpty() && record.result != FillRecord.Result.EMAIL_HIDDEN) {
            builder.neutralText(R.string.fill_site_settings)
                    .onNeutral((dialog, which) ->
                            showSiteDialog(FillHistory.getSite(this, record.packageName, record.site)));
        }
        builder.show();
    }

    private void showSiteDialog(SiteProfile site) {
        new MaterialDialog.Builder(this)
                .title(getPlace(site.packageName, site.site))
                .items(R.array.fill_site_actions)
                .itemsCallbackSingleChoice(site.action.ordinal(), (dialog, view, which, text) -> {
                    if (which >= 0) {
                        // 对话框打开期间可能又学到了新的输入框
                        SiteProfile latest = FillHistory.getSite(this, site.packageName, site.site);
                        latest.action = SiteProfile.Action.values()[which];
                        FillHistory.saveSite(this, latest);
                        refresh();
                    }
                    return true;
                })
                .positiveText(R.string.confirm)
                .negativeText(R.string.cancel)
                .neutralText(R.string.fill_site_forget)
                .onNeutral((dialog, which) -> {
                    FillHistory.removeSite(this, site);
                    refresh();
                })
                .show();
    }

    private void showClearDialog() {
        new MaterialDialog.Builder(this)
                .title(R.string.clear_all)
                .content(mShowSites ? R.string.clear_fill_sites_prompt : R.string.clear_fill_records_prompt)
                .negativeText(R.string.cancel)
                .positiveText(R.string.confirm)
                .onPositive((dialog, which) -> {
                    if (mShowSites) {
                        FillHistory.clearSites(this);
                    } else {
                        FillHistory.clearRecords(this);
                    }
                    refresh();
                })
                .show();
    }

    /** 网站显示网址，应用显示名称 */
    private String getPlace(String packageName, String site) {
        if (!site.isEmpty()) {
            return site;
        }
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return packageName;
        }
    }

    private static int getResultText(FillRecord.Result result) {
        switch (result) {
            case FILLED:
                return R.string.fill_result_filled;
            case TYPED:
                return R.string.fill_result_typed;
            case CORRECTED:
                return R.string.fill_result_corrected;
            case COPIED:
                return R.string.fill_result_copied;
            case NO_PAGE:
                return R.string.fill_result_no_page;
            case NO_INPUT:
                return R.string.fill_result_no_input;
            case REJECTED:
                return R.string.fill_result_rejected;
            case IDENTIFIER_UNKNOWN:
                return R.string.fill_result_identifier_unknown;
            case IDENTIFIER_NOT_FOUND:
                return R.string.fill_result_identifier_not_found;
            case IDENTIFIER_NOT_SELECTED:
                return R.string.fill_result_identifier_not_selected;
            case SERVICE_OFF:
                return R.string.fill_result_service_off;
            case EMAIL_UNRECOGNIZED:
                return R.string.fill_result_email_unrecognized;
            default:
                return R.string.fill_result_email_hidden;
        }
    }

    private static int getResultHelp(FillRecord.Result result) {
        switch (result) {
            case FILLED:
                return R.string.fill_help_filled;
            case TYPED:
            case CORRECTED:
                return R.string.fill_help_learned;
            case COPIED:
                return R.string.fill_help_copied;
            case NO_PAGE:
                return R.string.fill_help_no_page;
            case NO_INPUT:
            case REJECTED:
                return R.string.fill_help_no_input;
            case IDENTIFIER_UNKNOWN:
            case IDENTIFIER_NOT_FOUND:
            case IDENTIFIER_NOT_SELECTED:
                return R.string.fill_help_identifier;
            case SERVICE_OFF:
                return R.string.fill_help_service_off;
            case EMAIL_UNRECOGNIZED:
                return R.string.fill_help_email_unrecognized;
            default:
                return R.string.fill_help_email_hidden;
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_fill_history, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case android.R.id.home:
                onBackPressed();
                return true;
            case R.id.action_clear:
                showClearDialog();
                return true;
            default:
                return super.onOptionsItemSelected(item);
        }
    }

    private abstract static class TwoLineAdapter<T> extends ArrayAdapter<T> {

        TwoLineAdapter(Context context, List<T> items) {
            super(context, android.R.layout.simple_list_item_2, android.R.id.text1, items);
        }

        abstract String getTitle(T item);

        abstract String getSummary(T item);

        @NonNull
        @Override
        public View getView(int position, View convertView, @NonNull ViewGroup parent) {
            View view = super.getView(position, convertView, parent);
            T item = getItem(position);
            ((TextView) view.findViewById(android.R.id.text1)).setText(getTitle(item));
            ((TextView) view.findViewById(android.R.id.text2)).setText(getSummary(item));
            return view;
        }
    }
}
