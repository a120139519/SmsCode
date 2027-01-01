package com.github.tianma8023.smscode.entity;

import android.os.Parcel;
import android.os.Parcelable;

import com.github.tianma8023.smscode.backup.BackupConst;
import com.google.gson.annotations.Expose;
import com.google.gson.annotations.SerializedName;

import org.greenrobot.greendao.annotation.Entity;
import org.greenrobot.greendao.annotation.Generated;
import org.greenrobot.greendao.annotation.Id;
import org.greenrobot.greendao.annotation.Index;
import org.greenrobot.greendao.annotation.NotNull;

import java.util.Objects;

@Entity(
        indexes = {
            @Index(value = "company, codeKeyword, codeRegex", unique = true)
        }
)
public class SmsCodeRule implements Parcelable {

    /**
     * id
     */
    @Id(autoincrement = true)
    private Long id;

    /**
     * company or company or organization name
     */
    @SerializedName(BackupConst.KEY_COMPANY)
    @Expose
    private String company;

    /**
     * verification code keyword
     */
    @SerializedName(BackupConst.KEY_CODE_KEYWORD)
    @Expose
    @NotNull
    private String codeKeyword;

    /**
     * verification code regex
     */
    @SerializedName(BackupConst.KEY_CODE_REGEX)
    @Expose
    @NotNull
    private String codeRegex;

    /**
     * rule name given by user, may be null
     */
    @SerializedName(BackupConst.KEY_NAME)
    @Expose
    private String name;

    /**
     * the text right before the web identifier, null or empty if the SMS doesn't have one
     */
    @SerializedName(BackupConst.KEY_IDENTIFIER_KEYWORD)
    @Expose
    private String identifierKeyword;

    public SmsCodeRule(String company, @NotNull String codeKeyword,
                       @NotNull String codeRegex) {
        this.company = company;
        this.codeKeyword = codeKeyword;
        this.codeRegex = codeRegex;
    }

    private SmsCodeRule(Parcel in) {
        if (in.readByte() == 0) {
            id = null;
        } else {
            id = in.readLong();
        }
        company = in.readString();
        codeKeyword = in.readString();
        codeRegex = in.readString();
        name = in.readString();
        identifierKeyword = in.readString();
    }

    @Generated(hash = 1135501737)
    public SmsCodeRule() {
    }

    @Generated(hash = 1692836498)
    public SmsCodeRule(Long id, String company, @NotNull String codeKeyword,
            @NotNull String codeRegex, String name, String identifierKeyword) {
        this.id = id;
        this.company = company;
        this.codeKeyword = codeKeyword;
        this.codeRegex = codeRegex;
        this.name = name;
        this.identifierKeyword = identifierKeyword;
    }

    public String getCompany() {
        return company;
    }

    public void setCompany(String company) {
        this.company = company;
    }

    public String getCodeKeyword() {
        return codeKeyword;
    }

    public void setCodeKeyword(String codeKeyword) {
        this.codeKeyword = codeKeyword;
    }

    public String getCodeRegex() {
        return codeRegex;
    }

    public void setCodeRegex(String codeRegex) {
        this.codeRegex = codeRegex;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getIdentifierKeyword() {
        return identifierKeyword;
    }

    public void setIdentifierKeyword(String identifierKeyword) {
        this.identifierKeyword = identifierKeyword;
    }

    public Long getId() {
        return this.id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof SmsCodeRule)) return false;
        SmsCodeRule that = (SmsCodeRule) o;
        return Objects.equals(company, that.company) &&
                Objects.equals(codeKeyword, that.codeKeyword) &&
                Objects.equals(codeRegex, that.codeRegex);
    }

    @Override
    public int hashCode() {
        return Objects.hash(company, codeKeyword, codeRegex);
    }

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        if (id == null) {
            dest.writeByte((byte) 0);
        } else {
            dest.writeByte((byte) 1);
            dest.writeLong(id);
        }
        dest.writeString(company);
        dest.writeString(codeKeyword);
        dest.writeString(codeRegex);
        dest.writeString(name);
        dest.writeString(identifierKeyword);
    }

    public static final Creator<SmsCodeRule> CREATOR = new Creator<SmsCodeRule>() {
        @Override
        public SmsCodeRule createFromParcel(Parcel in) {
            return new SmsCodeRule(in);
        }

        @Override
        public SmsCodeRule[] newArray(int size) {
            return new SmsCodeRule[size];
        }
    };

    public void copyFrom(SmsCodeRule newRule) {
        this.id = newRule.id;
        this.company = newRule.company;
        this.codeKeyword = newRule.codeKeyword;
        this.codeRegex = newRule.codeRegex;
        this.name = newRule.name;
        this.identifierKeyword = newRule.identifierKeyword;
    }

    @Override
    public String toString() {
        return "SmsCodeRule{" +
                "company='" + company + '\'' +
                ", codeKeyword='" + codeKeyword + '\'' +
                ", codeRegex='" + codeRegex + '\'' +
                ", name='" + name + '\'' +
                ", identifierKeyword='" + identifierKeyword + '\'' +
                '}';
    }
}