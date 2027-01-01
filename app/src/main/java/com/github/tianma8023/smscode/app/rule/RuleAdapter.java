package com.github.tianma8023.smscode.app.rule;

import android.text.TextUtils;
import android.view.ContextMenu;
import android.view.View;

import com.chad.library.adapter.base.BaseQuickAdapter;
import com.chad.library.adapter.base.BaseViewHolder;
import com.github.tianma8023.smscode.R;
import com.github.tianma8023.smscode.adapter.OnCreateItemContextMenuListener;
import com.github.tianma8023.smscode.entity.SmsCodeRule;

import java.util.List;

public class RuleAdapter extends BaseQuickAdapter<SmsCodeRule, BaseViewHolder> {

    private OnCreateItemContextMenuListener mContextMenuListener;

    RuleAdapter(List<SmsCodeRule> ruleList) {
        super(R.layout.item_rule, ruleList);
    }

    @Override
    protected void convert(BaseViewHolder helper, SmsCodeRule item) {
        String name = TextUtils.isEmpty(item.getName()) ? item.getCompany() : item.getName();
        int summaryId = TextUtils.isEmpty(item.getIdentifierKeyword())
                ? R.string.rule_summary : R.string.rule_summary_with_identifier;
        helper.setText(R.id.rule_name_text_view, name)
                .setText(R.id.rule_summary_text_view, mContext.getString(summaryId,
                        item.getCompany(), item.getCodeKeyword(), item.getIdentifierKeyword()));
    }

    public void setContextMenuListener(OnCreateItemContextMenuListener contextMenuListener) {
        mContextMenuListener = contextMenuListener;
    }

    @Override
    public void onBindViewHolder(BaseViewHolder holder, int position) {
        super.onBindViewHolder(holder, position);

        final int pos = position;
        holder.itemView.setOnCreateContextMenuListener(new View.OnCreateContextMenuListener() {
            @Override
            public void onCreateContextMenu(ContextMenu menu, View v, ContextMenu.ContextMenuInfo menuInfo) {
                if (mContextMenuListener != null) {
                    mContextMenuListener.onCreateItemContextMenu(menu, v, menuInfo, pos);
                }
            }
        });
    }

    public void addRule(SmsCodeRule newRule) {
        if (!getData().contains(newRule)) {
            addData(newRule);
        }
    }

    public void addRule(List<SmsCodeRule> ruleList) {
        addData(ruleList);
    }

    public void addRule(int position, SmsCodeRule newRule) {
        if (!getData().contains(newRule)) {
            addData(position, newRule);
        }
    }

    public void updateAt(int position, SmsCodeRule updatedRule) {
        SmsCodeRule item = getItem(position);
        if (item != null) {
            item.copyFrom(updatedRule);
            notifyDataSetChanged();
        }
    }

    public void removeItemAt(int position) {
        remove(position);
    }

    public List<SmsCodeRule> getRuleList() {
        return getData();
    }

    public void setRules(List<SmsCodeRule> ruleList) {
        setNewData(ruleList);
    }
}
