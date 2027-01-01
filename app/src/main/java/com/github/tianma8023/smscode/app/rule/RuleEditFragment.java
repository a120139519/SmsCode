package com.github.tianma8023.smscode.app.rule;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import com.afollestad.materialdialogs.MaterialDialog;
import com.github.tianma8023.smscode.R;
import com.github.tianma8023.smscode.constant.Const;
import com.github.tianma8023.smscode.db.DBManager;
import com.github.tianma8023.smscode.entity.SmsCodeRule;
import com.github.tianma8023.smscode.event.Event;
import com.github.tianma8023.smscode.event.XEventBus;
import com.github.tianma8023.smscode.utils.SmsCodeUtils;
import com.github.tianma8023.smscode.utils.SmsRuleGenerator;
import com.github.tianma8023.smscode.utils.SmsRuleParser;
import com.github.tianma8023.smscode.utils.Utils;
import com.github.tianma8023.smscode.utils.WebIdentifierParser;
import com.github.tianma8023.smscode.widget.TextWatcherAdapter;
import com.google.android.material.textfield.TextInputEditText;

import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import androidx.annotation.IntDef;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.widget.AppCompatSpinner;
import androidx.fragment.app.Fragment;
import butterknife.BindView;
import butterknife.ButterKnife;

/**
 * Rule edit fragment
 */
public class RuleEditFragment extends Fragment {

    public static final int EDIT_TYPE_CREATE = 1;
    public static final int EDIT_TYPE_UPDATE = 2;

    @IntDef({EDIT_TYPE_CREATE, EDIT_TYPE_UPDATE})
    public @interface RuleEditType {
    }

    private static final String KEY_RULE_EDIT_TYPE = "rule_edit_type";
    private static final String KEY_CODE_RULE = "code_rule";

    @BindView(R.id.rule_name_edit_text)
    TextInputEditText mNameEditText;

    @BindView(R.id.rule_identifier_keyword_edit_text)
    TextInputEditText mIdentifierKeywordEditText;

    @BindView(R.id.rule_test_edit_text)
    EditText mTestEditText;

    @BindView(R.id.rule_test_result)
    TextView mTestResultView;

    @BindView(R.id.rule_generate_button)
    Button mGenerateButton;

    @BindView(R.id.rule_company_edit_text)
    TextInputEditText mCompanyEditText;

    @BindView(R.id.rule_keyword_edit_text)
    TextInputEditText mKeywordEditText;

    @BindView(R.id.rule_code_regex_quick_choose)
    Button mQuickChooseBtn;

    @BindView(R.id.rule_code_regex_edit_text)
    TextInputEditText mCodeRegexEditText;

    private Activity mActivity;

    private int mCodeTypeIndex = 0;

    private int mRuleEditType;
    private SmsCodeRule mCodeRule;

    public static RuleEditFragment newInstance(int ruleEditType, SmsCodeRule codeRule) {
        Bundle args = new Bundle();
        args.putInt(KEY_RULE_EDIT_TYPE, ruleEditType);
        args.putParcelable(KEY_CODE_RULE, codeRule);
        RuleEditFragment fragment = new RuleEditFragment();
        fragment.setArguments(args);
        return fragment;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setHasOptionsMenu(true);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container, Bundle savedInstanceState) {
        View rootView = inflater.inflate(R.layout.fragment_rule_edit, container, false);
        ButterKnife.bind(this, rootView);
        return rootView;
    }

    @Override
    public void onActivityCreated(@Nullable Bundle savedInstanceState) {
        super.onActivityCreated(savedInstanceState);
        mActivity = getActivity();
        mQuickChooseBtn.setOnClickListener(v -> showQuickChooseDialog());

        mGenerateButton.setOnClickListener(v -> chooseCode());

        mCodeRegexEditText.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                saveIfValid();
                return true;
            }
            return false;
        });
        initArguments();

        TextWatcherAdapter testWatcher = new TextWatcherAdapter() {
            @Override
            public void afterTextChanged(Editable s) {
                refreshTestResult();
            }
        };
        for (EditText editText : new EditText[]{mCompanyEditText, mIdentifierKeywordEditText,
                mKeywordEditText, mCodeRegexEditText, mTestEditText}) {
            editText.addTextChangedListener(testWatcher);
        }
    }

    @Override
    public void onStart() {
        super.onStart();
        XEventBus.register(this);
    }

    @Override
    public void onStop() {
        super.onStop();
        XEventBus.unregister(this);
    }

    private void initArguments() {
        Bundle args = getArguments();
        if (args == null) {
            return;
        }
        mRuleEditType = args.getInt(KEY_RULE_EDIT_TYPE);
        mCodeRule = args.getParcelable(KEY_CODE_RULE);
        if (mRuleEditType == EDIT_TYPE_UPDATE && mCodeRule != null) {
            showRule(mCodeRule);
        } else {
            loadTemplate();
        }
    }

    /** 让用户指出短信里的验证码，再指出识别码，然后产生规则 */
    private void chooseCode() {
        String sms = getText(mTestEditText);
        if (sms.trim().isEmpty()) {
            showToast(R.string.rule_generate_sms_empty);
            return;
        }
        List<SmsRuleGenerator.Token> codes = SmsRuleGenerator.findCodes(sms);
        if (codes.isEmpty()) {
            showToast(R.string.rule_generate_no_code);
            return;
        }
        List<String> items = new ArrayList<>();
        for (SmsRuleGenerator.Token code : codes) {
            items.add(code.text);
        }
        new MaterialDialog.Builder(mActivity)
                .title(R.string.rule_generate_choose_code)
                .items(items)
                .itemsCallback((dialog, view, position, text) -> chooseIdentifier(sms, codes.get(position)))
                .negativeText(R.string.cancel)
                .show();
    }

    private void chooseIdentifier(String sms, SmsRuleGenerator.Token code) {
        List<SmsRuleGenerator.Token> identifiers = SmsRuleGenerator.findIdentifiers(sms, code);
        if (identifiers.isEmpty()) {
            generateRule(sms, code, null);
            return;
        }
        List<String> items = new ArrayList<>();
        for (SmsRuleGenerator.Token identifier : identifiers) {
            items.add(identifier.text);
        }
        items.add(getString(R.string.rule_generate_no_identifier));
        new MaterialDialog.Builder(mActivity)
                .title(R.string.rule_generate_choose_identifier)
                .items(items)
                .itemsCallback((dialog, view, position, text) -> generateRule(sms, code,
                        position < identifiers.size() ? identifiers.get(position) : null))
                .negativeText(R.string.cancel)
                .show();
    }

    private void generateRule(String sms, SmsRuleGenerator.Token code, SmsRuleGenerator.Token identifier) {
        SmsCodeRule rule = SmsRuleGenerator.generate(sms, code, identifier);
        if (rule == null) {
            showToast(R.string.rule_generate_failed);
            return;
        }
        if (getTrimmedText(mNameEditText).isEmpty()) {
            mNameEditText.setText(rule.getName());
        }
        mCompanyEditText.setText(rule.getCompany());
        mIdentifierKeywordEditText.setText(rule.getIdentifierKeyword());
        mKeywordEditText.setText(rule.getCodeKeyword());
        mCodeRegexEditText.setText("");
        if (rule.getCompany().isEmpty()) {
            mCompanyEditText.requestFocus();
            showToast(R.string.rule_generate_company_needed);
        } else {
            showToast(R.string.rule_generate_done);
        }
    }

    private void showToast(@StringRes int textId) {
        Toast.makeText(mActivity, textId, Toast.LENGTH_LONG).show();
    }

    private void showQuickChooseDialog() {
        final String[] codeTypes = mActivity.getResources().getStringArray(R.array.sms_code_type_list);

        final View dialogView = LayoutInflater.from(mActivity).inflate(R.layout.dialog_code_regex_quick_chcoose, null);
        final AppCompatSpinner spinner = dialogView.findViewById(R.id.rule_code_type_spinner);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                mCodeTypeIndex = position;
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        final TextInputEditText codeLenEditText = dialogView.findViewById(R.id.code_rule_length_edit_text);

        MaterialDialog quickChooseDialog = new MaterialDialog.Builder(mActivity)
                .title(R.string.quick_choose)
                .customView(dialogView, false)
                .negativeText(R.string.cancel)
                .onNegative((dialog, which) -> dialog.dismiss())
                .positiveText(R.string.confirm)
                .onPositive((dialog, which) -> {
                    String codeType = codeTypes[mCodeTypeIndex];
                    String codeLenText = codeLenEditText.getText().toString();

                    if (TextUtils.isEmpty(codeLenText)) {
                        codeLenEditText.setError(getString(R.string.code_length_empty_prompt));
                        return;
                    }
                    // (?<![0-9])[0-9]{4}(?![0-9])
                    String format = "(?<!%s)%s{%s}(?!%s)";
                    String codeRegex = String.format(format, codeType, codeType, codeLenText, codeType);
                    setText(mCodeRegexEditText, codeRegex);
                    dialog.dismiss();
                })
                .autoDismiss(false)
                .build();
        quickChooseDialog.show();
    }

    private void setText(EditText editText, CharSequence text) {
        if (!TextUtils.isEmpty(text)) {
            editText.setText(text);
            editText.setSelection(text.length());
        }
    }

    private String getText(EditText editText) {
        return editText.getText().toString();
    }

    private String getTrimmedText(EditText editText) {
        return getText(editText).trim();
    }

    private void setError(EditText editText, @StringRes int textId) {
        setError(editText, getString(textId));
    }

    private void setError(EditText editText, String error) {
        editText.setError(error);
    }

    @Override
    public void onCreateOptionsMenu(Menu menu, MenuInflater inflater) {
        inflater.inflate(R.menu.menu_edit_rule, menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case R.id.action_rules_tick:
                saveIfValid();
                break;
            case R.id.action_save_as_template:
                saveAsTemplate();
                break;
            case R.id.action_rule_help:
                showCodeRuleHelp();
                break;
            default:
                return super.onOptionsItemSelected(item);
        }
        return true;
    }

    private void saveIfValid() {
        if (!checkValid()) {
            return;
        }

        InputMethodManager imeManager = (InputMethodManager) mActivity.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imeManager != null && imeManager.isActive()) {
            imeManager.hideSoftInputFromWindow(
                    mCodeRegexEditText.getWindowToken(), InputMethodManager.HIDE_NOT_ALWAYS);
        }

        SmsCodeRule rule = readRule();
        rule.setId(mRuleEditType == EDIT_TYPE_UPDATE ? mCodeRule.getId() : null);
        if (TextUtils.isEmpty(rule.getName())) {
            rule.setName(rule.getCompany());
        }

        DBManager dbManager = DBManager.get(mActivity);
        if (dbManager.isSmsCodeRuleExists(rule)) {
            Toast.makeText(mActivity, R.string.rule_duplicated_prompt, Toast.LENGTH_LONG).show();
            return;
        }
        if (mRuleEditType == EDIT_TYPE_CREATE) {
            rule.setId(dbManager.addSmsCodeRule(rule));
        } else {
            dbManager.updateSmsCodeRule(rule);
        }
        XEventBus.post(new Event.OnRuleCreateOrUpdate(mRuleEditType, rule));
        mActivity.onBackPressed();
    }

    /**
     * 读取界面上的规则，不含 id
     */
    private SmsCodeRule readRule() {
        SmsCodeRule rule = new SmsCodeRule(getTrimmedText(mCompanyEditText),
                getTrimmedText(mKeywordEditText), getText(mCodeRegexEditText));
        rule.setName(getTrimmedText(mNameEditText));
        rule.setIdentifierKeyword(getTrimmedText(mIdentifierKeywordEditText));
        return rule;
    }

    private void showRule(SmsCodeRule rule) {
        setText(mNameEditText, rule.getName());
        setText(mCompanyEditText, rule.getCompany());
        setText(mIdentifierKeywordEditText, rule.getIdentifierKeyword());
        setText(mKeywordEditText, rule.getCodeKeyword());
        setText(mCodeRegexEditText, rule.getCodeRegex());
    }

    /**
     * 用界面上的规则解析粘贴的短信，并显示结果
     */
    private void refreshTestResult() {
        String content = getText(mTestEditText);
        if (TextUtils.isEmpty(content)) {
            mTestResultView.setVisibility(View.GONE);
            return;
        }
        mTestResultView.setVisibility(View.VISIBLE);

        SmsCodeRule rule = readRule();
        if (rule.getCompany().isEmpty() || rule.getCodeKeyword().isEmpty()
                || !SmsRuleParser.matches(rule, content)) {
            mTestResultView.setText(R.string.rule_test_not_matched);
            return;
        }

        List<SmsCodeRule> rules = Collections.singletonList(rule);
        String identifier = SmsRuleParser.parseWebIdentifier(rules, content);
        String identifierText;
        if (identifier == null) {
            identifierText = getString(R.string.rule_test_identifier_none);
        } else if (WebIdentifierParser.UNKNOWN.equals(identifier)) {
            identifierText = getString(R.string.rule_test_identifier_unknown);
        } else {
            identifierText = getString(R.string.rule_test_identifier, identifier);
        }
        String code = SmsCodeUtils.parseSmsCode(mActivity, rules, content);
        String codeText = TextUtils.isEmpty(code) ? getString(R.string.rule_test_code_none)
                : getString(R.string.rule_test_code, code);
        mTestResultView.setText(identifierText + "\n" + codeText);
    }

    private boolean checkValid() {
        boolean valid = true;
        if (getTrimmedText(mCompanyEditText).isEmpty()) {
            setError(mCompanyEditText, R.string.rule_company_empty_hint);
            valid = false;
        }

        if (getTrimmedText(mKeywordEditText).isEmpty()) {
            setError(mKeywordEditText, R.string.rule_keyword_empty_hint);
            valid = false;
        }

        try {
            Pattern.compile(getText(mCodeRegexEditText));
        } catch (PatternSyntaxException e) {
            setError(mCodeRegexEditText, R.string.rule_code_regex_invalid);
            valid = false;
        }
        return valid;
    }

    private void loadTemplate() {
        ExecutorService singleThreadPool = Executors.newSingleThreadExecutor();
        singleThreadPool.execute(() -> {
            SmsCodeRule template = TemplateRuleManager.loadTemplate(mActivity);
            XEventBus.post(new Event.TemplateLoadEvent(template));
        });
        singleThreadPool.shutdown();
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onTemplateLoaded(Event.TemplateLoadEvent event) {
        mCodeRule = event.template;

        showRule(mCodeRule);
    }

    private void saveAsTemplate() {
        // clear error info
        setError(mCompanyEditText, null);
        setError(mKeywordEditText, null);
        setError(mCodeRegexEditText, null);

        SmsCodeRule template = readRule();
        ExecutorService singleThreadPool = Executors.newSingleThreadExecutor();
        singleThreadPool.execute(() -> {
            boolean result = TemplateRuleManager.saveTemplate(mActivity, template);
            XEventBus.post(new Event.TemplateSaveEvent(result));
        });
        singleThreadPool.shutdown();
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onTemplateSaved(Event.TemplateSaveEvent event) {
        @StringRes int msg;
        if (event.success) {
            msg = R.string.save_template_succeed;
        } else {
            msg = R.string.save_template_failed;
        }
        Toast.makeText(mActivity, msg, Toast.LENGTH_SHORT).show();
    }

    private void showCodeRuleHelp() {
        String ruleHelpUrl = Utils.getProjectDocUrl(Const.PROJECT_DOC_BASE_URL, Const.DOC_SMS_CODE_RULE_HELP);
        Utils.showWebPage(mActivity, ruleHelpUrl);
    }

}
