package com.github.tianma8023.smscode.utils;

import java.text.Normalizer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从 Email 通知中解析验证码。
 * 不依靠固定的句子，而是给信里每个字串评分：本身像不像验证码、旁边的文字怎么称呼它、整封信在讲什么。
 */
public class EmailCodeParser {

    public static class Result {
        public static final Result NONE = new Result("", false, false, false);

        /** 没有时为空字符串 */
        public final String code;
        /** 是否有把握。没有把握时，要另外确认手机画面正在等 Email 验证码才能使用 */
        public final boolean certain;
        /** 信里有像验证码的字串，但不一定认得出是哪一个 */
        public final boolean codeSeen;
        /** 内容提到验证、登入等。没有提到时，很可能只是无关的信 */
        public final boolean related;

        public Result(String code, boolean certain, boolean codeSeen, boolean related) {
            this.code = code;
            this.certain = certain;
            this.codeSeen = codeSeen;
            this.related = related;
        }
    }

    /** 明确称为验证码的文字 */
    private static final Pattern NAME = Pattern.compile(
            "(?:驗證|验证|認證|认证|校驗|校验|確認|确认|登入|登录|登錄|動態|动态|安全|一次性|單次|单次|啟用|启用|激活|開通|开通|綁定|绑定|重設|重设|簡訊|短信|信件|郵件|邮件|簽署|臨時|临时)"
                    + "用?的?(?:密碼|密码|代碼|代码|碼|码|序號|文字|數字|数字)"
                    + "|(?:二階段|兩步驟|两步|雙重|双重)(?:驗證|验证|認證|认证)"
                    + "|(?:認証|確認|ログイン|ワンタイム|セキュリティ)用?の?(?:コード|パスワード|番号|キー)"
                    + "|인증\\s*(?:번호|코드)|확인\\s*코드|일회용\\s*비밀번호"
                    + "|(?:verification|security|confirmation|authentication|activation|access|device|temporary|log-?in|sign-?in"
                    + "|one[- ]?time|single[- ]use|2fa)[- ]?(?:log-?in |sign-?in )?(?:pass)?(?:code|password|pin|token)"
                    + "|(?<![a-z])(?:otp|passcode|pin)(?![a-z])"
                    // 例如 "Your Example code is 123456"
                    + "|(?<![a-z])your (?:[\\w.]+ ){0,3}code(?: is|:)|(?:is|are) your (?:[\\w.]+ ){0,3}code(?![a-z])"
                    + "|c[oó]digo de (?:verificaci[oó]n|verificação|acceso|acesso|seguridad|segurança|confirma\\w+)"
                    + "|code de (?:vérification|sécurité|confirmation|connexion)|codice di (?:verifica|sicurezza|accesso)"
                    + "|(?:bestätigungs|sicherheits|verifizierungs|anmelde|einmal)(?:code|passwort|kennwort)"
                    + "|(?:inlog|verificatie|beveiligings)code|код подтверждения|одноразовый (?:код|пароль)"
                    + "|mã xác (?:thực|minh|nhận)|doğrulama kodu|kode verifikasi|รหัส(?:ยืนยัน| ?otp)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** 可能是验证码，也可能是其他代码 */
    private static final Pattern WEAK_NAME = Pattern.compile(
            "代碼|代码|密碼|密码|碼|码|文字|字母|數字|数字|驗證|验证|認證|认证|コード|番号|코드|번호"
                    + "|(?<![a-z])(?:codes?|(?:this|following) number|token|digits|characters|password|c[oó]digo|codice|kode|kodunuz)(?![a-z])|(?<![а-я])код(?![а-я])",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** 其他号码的名称 */
    private static final Pattern OTHER_NAME = Pattern.compile(
            "(?:兌換|兑换|領取|领取|保單|班級|地址|授權|授权|車號|車牌|車次|團號|团号|訂單|订单|訂位|订位|訂房|預訂|预订|單號|单号|編號|编号|代號|代号|序號|序号|學號|取件|取貨|取货|取票|提貨|提货|課程|课程"
                    + "|發票|发票|用戶|用户|統編|郵遞|金額|金额|合計|客服|電話|电话|專線|分機|末[四4三3]?[碼码]|尾[號号]|隨機碼"
                    + "|折扣|優惠|优惠|邀請|邀请|推薦|推荐|禮券|禮物卡|折價券|會議|会议)(?:代碼|代码|編號|號碼|碼|码|號)?"
                    + "|(?<![a-z])(?:order|booking|reservation|reference|ref|invoice|ticket|tracking|case|serial|licen[sc]e|gift ?card"
                    + "|coupon|promo|voucher|discount|referral|total|amount|ending|flight|room|gate|phone|call|tel|fax|ext|run|build"
                    + "|commit|issue|address|room|rma|transaction|password for|version|request|report|badge|suite|employee|plan|card|zip|postal|meeting|id|ip|no\\.?|confirmation number)"
                    + "(?: (?:code|key|number|no|id|in)\\.?)?(?![a-z])",
            Pattern.CASE_INSENSITIVE);

    /** 整封信与登入、注册或验证有关 */
    private static final Pattern PURPOSE = Pattern.compile(
            "驗證|验证|認證|认证|登入|登录|登錄|註冊|注册|啟用|启用|激活|入會|加入會員|身[分份]確認|(?:確認|确认)(?:您的|你的)?(?:信箱|郵箱|邮箱|身[分份]|本人)|完成付款|簽署"
                    + "|(?:重設|重设|忘記|忘记|變更|变更)密[碼码]|綁定|绑定|開通|开通|帳號保護|账号保护"
                    + "|(?:信箱|郵箱|邮箱|e-?mail|メール(?:アドレス)?)の? ?(?:確認|确认)|認証|ログイン|登録|인증|로그인"
                    + "|verif|(?<![a-z])sign(?:ed|ing)?[- ](?:in|up)|(?<![a-z])log(?:ging)?[- ]?in(?![a-z])|authenticat|activat"
                    + "|confirm (?:your|it|this)|authoriz|secure (?:access|message)|reset your password|finish signing"
                    + "|(?:iniciar?|inicia) sesi[oó]n|acess|entrar|se connecter|connexion|vérif|anmeld|bestätig|подтвер|xác (?:thực|minh|nhận)|doğrula|inlog",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern EXPIRY = Pattern.compile(
            "有效|失效|逾時|過期|限用一次|有効期限|expire|valid for|only work for|caduca|scade|이내"
                    + "|[0-9]+ ?(?:分[鐘钟]|小時|小时)(?:內|内|後|后)", Pattern.CASE_INSENSITIVE);

    /** 提醒不要把它告诉别人，只有验证码会这样写 */
    private static final Pattern SECRECY = Pattern.compile(
            "(?:勿|不要|別|别)(?:將|把|向|與|与|對|对)?[^。.!?！？\\n]{0,10}(?:分享|告訴|告诉|告知|透露|提供|外洩|外泄|轉寄|转发)"
                    + "|(?:do not|don't|don’t|never) (?:share|forward|give|tell)|can only be used once|教えない",
            Pattern.CASE_INSENSITIVE);

    /** 要求用户输入的文字，紧接在验证码前面或后面 */
    private static final Pattern ENTER_BEFORE = Pattern.compile(
            "(?:輸入|输入|填入|填寫|填写|填回|請以|请以|請使用|请使用|複製|复制|貼上|粘贴|入力"
                    + "|(?<![a-z])(?:enter|type|use|using|copy|paste|introduce|ingresa|introduza|digite|saisissez|entrez|inserisci|nhập|masukkan)(?![a-z]))"
                    + "[^。.!?！？]{0,40}$", Pattern.CASE_INSENSITIVE);
    private static final Pattern ENTER_AFTER = Pattern.compile(
            "^[\\s\"”」』)\\]】,，]*(?:以|來)?(?:填入|輸入|输入|填寫|完成|啟用|启用|登入|을 입력|를 입력|を入力"
                    + "|(?:to|and|in) (?:verify|confirm|log|sign|continue|finish|activate|the app)"
                    + "|(?:use|enter|type|copy|paste) (?:this|the|it)(?![a-z])"
                    + "|[^。.!?！？]{0,12}(?:輸入|输入|填入|使用)(?:這|这|此|以上|上述|本))", Pattern.CASE_INSENSITIVE);
    /** 引出后面的内容，例如 "以下是您申请的驗證碼" */
    private static final Pattern INTRODUCE = Pattern.compile(
            "以下|下列|下方|如下|下面|次の|아래|(?<![a-z])(?:following|below|here(?: is|'s|’s)|voici)(?![a-z])|a continuación",
            Pattern.CASE_INSENSITIVE);
    /** 例如 "08:30 從 1430"、"from 1500" 中的时刻 */
    private static final Pattern BEFORE_TIME = Pattern.compile(
            "(?:(?<![a-z])(?:from|at|until|till|opens?|by)|[於于在到至])\\s*\\z", Pattern.CASE_INSENSITIVE);
    /** 例如 "123456 is your Example code"、"123456 是你的登入碼" */
    private static final Pattern NAMED_AFTER = Pattern.compile(
            "^[\\s\"”」』)\\]】]*(?:is|are|是|為|为)\\s*(?:your|you|你|您|本次)[^。.!?！？\\n]{0,30}?"
                    + "(?:code|password|pin|otp|碼|码)", Pattern.CASE_INSENSITIVE);

    /** 促销信里的折扣码，与验证码很像 */
    private static final Pattern PROMOTION = Pattern.compile(
            "優惠|优惠|折扣|promo|coupon|discount|voucher|referral|gift ?card|checkout|% ?off|[0-9] ?折"
                    + "|licen[sc]e key|票券", Pattern.CASE_INSENSITIVE);
    /** 订位代号也常写作 confirmation code，送货员也会要 PIN */
    private static final Pattern OTHER_USE = Pattern.compile(
            "(?<![a-z])(?:flight|boarding|itinerary|check-in|deliver(?:y|ed)|parcel|driver)(?![a-z])"
                    + "|issue #[0-9]|航班|班機|班机|登機|登机|訂房|订房|包裹|外送員", Pattern.CASE_INSENSITIVE);
    private static final Pattern MEETING = Pattern.compile("meeting id|(?:會議|会议) ?(?:id|號碼|号码)", Pattern.CASE_INSENSITIVE);
    private static final Pattern DEVELOPMENT = Pattern.compile("commit|pull request|(?<![A-Za-z])(?:PR|CI)(?![A-Za-z])");

    private static final String NOT_AFTER_WORD = "(?<![A-Za-z0-9])";
    private static final String NOT_BEFORE_WORD = "(?![A-Za-z0-9])";
    /** 依次是分段数字、逐个隔开的数字、分段英数字、一般英数字 */
    private static final Pattern CODE = Pattern.compile(SegmentedCode.REGEX
            + "|" + NOT_AFTER_WORD + "(?<![0-9] )[0-9](?: [0-9]){3,7}(?! ?[0-9])" + NOT_BEFORE_WORD
            + "|" + NOT_AFTER_WORD + "(?<![A-Za-z0-9]-)(?=[0-9-]*[A-Z])([A-Z0-9]{3,4})-[A-Z0-9]{3,4}(?!-?[A-Za-z0-9])"
            + "|" + NOT_AFTER_WORD + "(?:[0-9]{4,8}|(?=[0-9]*[A-Za-z])[A-Za-z0-9]{4,10})" + NOT_BEFORE_WORD);

    /** 金额、日期、时间、编号、网址等的一部分 */
    private static final Pattern BEFORE_OTHER = Pattern.compile(
            "(?:[0-9][.:/-]|[$¥€£#@/_=©&]\\s*|[A-Za-z0-9]\\.|(?<![A-Za-z])(?:TWD|NTD?|USD|CNY|RMB)[$\\s]*|[A-Za-z]{2,}[0-9]*-)\\z", Pattern.CASE_INSENSITIVE);
    private static final Pattern AFTER_OTHER = Pattern.compile(
            "^(?:[.:/][0-9]|,[0-9]{3}(?![0-9])|-[A-Za-z0-9]|[@/_%=&*]|[.'’][A-Za-z]"
                    + "|\\s*(?:元|圓|圆|分[鐘钟]|秒|小時|小时|年|(?:mins?|minutes?|sec|hours?)(?![a-z])))", Pattern.CASE_INSENSITIVE);

    /** 关键字后面直接写明验证码，例如 "验证码为:"、"code is"、"验证码【" */
    private static final Pattern DIRECT = Pattern.compile(
            "^[\"”」』)\\]】]?\\s*(?:(?:是|為|为|(?:is|IS)(?![A-Za-z]))\\s*:?|:|(?=[【「『\\[]))\\s*[\"“「『(\\[【]?\\s*$");

    /** "Your code is INVALID" 这种句子里的词，不是验证码 */
    private static final Pattern WORD = Pattern.compile(
            "below|above|here|ready|valid|invalid|expired|required|enclosed|attached|secret|private|never|only|inside"
                    + "|shown|sent|your|please|code|null|https?|html|smtp|json", Pattern.CASE_INSENSITIVE);

    private static final int NAME_RANGE = 24;
    private static final int NEAR_RANGE = 80;
    private static final double CERTAIN_SCORE = 6;
    private static final double POSSIBLE_SCORE = 4;

    private EmailCodeParser() {
    }

    /**
     * @return 没有验证码或没有把握时返回空字符串
     */
    public static String parse(String content) {
        Result result = find("", content);
        return result.certain ? result.code : "";
    }

    /**
     * @param sender  寄件人，它的名称不会是验证码
     * @param content 主旨和内文
     */
    public static Result find(String sender, String content) {
        String text = normalize(content);
        boolean named = NAME.matcher(text).find();
        boolean purpose = PURPOSE.matcher(text).find();
        boolean secret = SECRECY.matcher(text).find();
        boolean expires = EXPIRY.matcher(text).find();
        boolean related = named || purpose || secret || WEAK_NAME.matcher(text).find();
        if (MEETING.matcher(text).find()) {
            return Result.NONE;
        }
        boolean promotion = PROMOTION.matcher(text).find();
        boolean otherUse = OTHER_USE.matcher(text).find();
        boolean development = DEVELOPMENT.matcher(text).find();
        double base = (named ? 1 : 0) + (purpose ? 1 : 0) + (secret ? 1 : 0) + (expires ? 1 : 0);

        String best = "";
        double bestScore = 0;
        String only = null;
        boolean codeSeen = false;
        boolean bestCertain = false;
        Matcher matcher = CODE.matcher(text);
        int from = 0;
        while (matcher.find(from)) {
            from = matcher.end();
            String code = matcher.group().replaceAll("[^A-Za-z0-9]", "");
            String before = text.substring(0, matcher.start());
            String after = text.substring(matcher.end());
            if (BEFORE_OTHER.matcher(before).find() || AFTER_OTHER.matcher(after).find()
                    || !code.matches(".*[0-9].*") && sender.contains(code) || WORD.matcher(code).matches()) {
                continue;
            }
            int label = findLabel(before);
            if (label == LABEL_OTHER) {
                continue;
            }
            boolean direct = label == LABEL_DIRECT;
            if (code.matches("(?:[01][0-9]|2[0-3])[0-5][0-9]") && BEFORE_TIME.matcher(before).find()
                    || code.matches("(?:19|20)[0-9]{2}") && label != LABEL_NAME && !direct) {
                continue;
            }
            double shape = scoreShape(code);
            if (shape == 0 && direct && isAcceptedWord(before, code, after)) {
                shape = 2;
            }
            if (shape == 0 || development && !code.matches("[0-9]+")) {
                continue;
            }
            codeSeen = true;
            // 信里只有一个像验证码的字串时，即使旁边的文字看不懂，也可能是它
            only = only == null || only.equals(code) ? code : "";
            boolean namedAfter = NAMED_AFTER.matcher(after).find();
            double context = direct || label == LABEL_NAME || namedAfter ? 4
                    : label == LABEL_WEAK_DIRECT ? 3 : label == LABEL_WEAK || isNear(text, matcher.start(), matcher.end()) ? 2 : 0;
            String nearby = before.substring(Math.max(0, before.length() - NEAR_RANGE));
            if (context == 0 && WEAK_NAME.matcher(nearby).find()) {
                context = 1;
            }
            if (label != LABEL_NAME && !direct && (INTRODUCE.matcher(nearby).find() || before.matches("(?s).*:\\s*"))) {
                context += 1;
            }
            boolean enter = ENTER_BEFORE.matcher(nearby).find() || ENTER_AFTER.matcher(after).find();
            if (enter) {
                context += 2;
            }
            if (before.matches("(?s)(?:.*\\n)?\\s*") && after.matches("(?s)\\s*(?:\\n.*)?")) {
                context += 1.5; // 自成一行
            } else if (before.matches("(?s).*[「『\"“【\\[]\\s*")) {
                context += 0.5;
            }
            if (context == 0) {
                continue;
            }
            double score = shape + context + base;
            if (score > bestScore) {
                bestScore = score;
                best = code;
                bestCertain = score >= CERTAIN_SCORE && (base > 0 || enter) && !otherUse && (!promotion || direct || namedAfter || label == LABEL_NAME);
            }
        }
        if (bestScore < POSSIBLE_SCORE) {
            best = only == null ? "" : only;
            bestCertain = false;
        }
        return new Result(best, bestCertain, codeSeen, related);
    }

    /** 全角字符转为半角，去掉看不见的字符 */
    public static String normalize(String content) {
        return Normalizer.normalize(content, Normalizer.Form.NFKC)
                .replaceAll("[\\u200B-\\u200F\\u2060\\uFEFF\\u00AD\\u034F]", "").replaceAll("[ \\t]+", " ");
    }

    /** 本身像不像验证码，单词则为 0 */
    private static double scoreShape(String code) {
        if (code.matches("[0-9]+")) {
            return code.matches("(?:19|20)[0-9]{2}") ? 0.5 : code.length() == 6 ? 3 : 2;
        }
        if (code.matches(".*[0-9].*")) {
            // 前者是 30mins、100MB，后者是 SAVE2027、iPhone17
            String letters = code.replaceAll("[0-9]", "");
            boolean word = letters.length() >= 3 && countHumps(letters) < 2 && !isConsonants(letters)
                    && WordLikeness.score(letters) >= 4;
            return code.matches("[0-9]+(?:[A-Za-z]{1,2}|[a-z]+)") || word && code.matches("[A-Za-z]+[0-9]+") ? 0 : 3;
        }
        double likeness = WordLikeness.score(code);
        int changes = countHumps(code);
        if (changes >= 2) {
            return likeness < 5.5 ? 3 : 0;
        }
        if (changes == 1) {
            return likeness < 4 ? 2.5 : 0;
        }
        if (code.matches("[A-Z]+")) {
            return code.length() == 4 || likeness >= 4.5 && !isConsonants(code) ? 0 : likeness < 4 ? 2 : 1.5;
        }
        return code.length() > 4 && (likeness < 3.6 || isConsonants(code)) ? 1.5 : 0;
    }

    /** 小写后面接大写的次数。GitHub 是 1，随机的大小写通常更多 */
    private static int countHumps(String letters) {
        return letters.replaceAll("[a-z](?=[A-Z])", "-").replaceAll("[^-]", "").length();
    }

    private static boolean isConsonants(String letters) {
        return letters.matches("[^aeiouyAEIOUY]{5,}");
    }

    /**
     * 看起来像单词，但前面直接写明它是验证码
     */
    private static boolean isAcceptedWord(String before, String code, String after) {
        if (code.matches("[0-9]+[a-z]+")) {
            return false;
        }
        // 句子还没结束，或后面才是真正的验证码，例如 "GitHub 123456"
        if (Pattern.compile("^\\s+(?:[a-z]|[0-9]{4,8}(?![0-9]))").matcher(after).find()) {
            return false;
        }
        boolean chinese = before.matches("(?s).*[\\u4e00-\\u9fff][^\\n]{0,6}");
        if (code.matches("[A-Z0-9]+")) {
            // 全部大写的信，无法与句子里的词区别
            return chinese || before.matches("(?s).*[a-z].{0,12}");
        }
        if (code.matches(".+[A-Z].*") || code.matches(".*[0-9].*")) {
            return true;
        }
        return chinese && Pattern.compile("^(?:\\s*$|\\s*\\n|[\"”」』)\\]】。,，;；])").matcher(after).find();
    }

    private static final int LABEL_NONE = 0;
    private static final int LABEL_OTHER = 1;
    private static final int LABEL_WEAK = 2;
    private static final int LABEL_WEAK_DIRECT = 3;
    private static final int LABEL_NAME = 4;
    private static final int LABEL_DIRECT = 5;

    /** 字串前面最靠近的名称是什么 */
    private static int findLabel(String before) {
        String range = before.substring(Math.max(0, before.length() - NAME_RANGE * 2));
        int name = lastEnd(NAME, range);
        int other = lastEnd(OTHER_NAME, range);
        int weak = lastEnd(WEAK_NAME, range);
        int nearest = Math.max(name, Math.max(other, weak));
        if (nearest == -1) {
            return LABEL_NONE;
        }
        String gap = range.substring(nearest);
        if (gap.length() > NAME_RANGE || gap.matches("(?s).*(?:[。!?！？;；,，]|\\.\\s).*")) {
            return LABEL_NONE;
        }
        if (name == nearest) {
            Matcher matcher = NAME.matcher(range);
            String found = "";
            while (matcher.find()) {
                found = matcher.group();
            }
            if (found.matches(".*[A-Za-z].*") && OTHER_NAME.matcher(found).find()) {
                return LABEL_OTHER; // 例如 "Your gift card code is"
            }
            boolean direct = DIRECT.matcher(gap).find() || range.substring(0, name).matches("(?s).*(?:is|:)") && gap.trim().isEmpty();
            return direct ? LABEL_DIRECT : LABEL_NAME;
        }
        return other == nearest ? LABEL_OTHER : DIRECT.matcher(gap).find() ? LABEL_WEAK_DIRECT : LABEL_WEAK;
    }

    private static int lastEnd(Pattern pattern, String text) {
        int end = -1;
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) {
            end = matcher.end();
        }
        return end;
    }

    /** 附近有没有明确的名称 */
    private static boolean isNear(String text, int start, int end) {
        return NAME.matcher(text.substring(Math.max(0, start - NEAR_RANGE), start)).find()
                || NAME.matcher(text.substring(end, Math.min(text.length(), end + NEAR_RANGE / 2))).find();
    }
}
