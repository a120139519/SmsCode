# Update Logs
- 27.01.02 v1.11.0
  1. Improve: email codes are found by scoring the whole mail instead of fixed wordings. Japanese, Korean, Spanish and other languages are supported
  2. Add: when not sure, a code is only filled if the page is waiting for an email code
  3. Add: when a code is not recognized, type or paste it once and the way this sender writes codes is remembered
  4. Fix: codes after words such as "account" were taken for amounts
- 27.01.02 v1.10.3
  1. Fix: email codes made of letters only, or with lower-case letters, were not recognized
  2. Fix: nothing was filled when a page had both a captcha and an email code box. The box named as the email (or SMS) code is now preferred
  3. Improve: wait up to 60 seconds for the page after an email code, so you can open the mail first
- 27.01.02 v1.10.2
  1. Fix: since 1.9.0, the web identifier was not selected and the code was not filled on Chrome pages and their pop-up windows
  2. Improve: wait up to 60 seconds for the page when there is a web identifier, and click the option again if it did not take effect
  3. Fix: payment options of the shop page were taken for web identifiers, so it stopped before the verification window appeared
  4. Improve: fill in pages whose content keeps changing
- 27.01.01 v1.10.1
  1. Optimize: No alert when no verification page appears on the phone, e.g. the code is used on a computer. It is only logged in the fill history
  2. Change: A mismatched web identifier is still not filled, but no longer shows an alert
  3. Optimize: Show the web identifier in the code notification
- 27.01.01 v1.10.0
  1. New: Read codes from Gmail, Outlook and other email notifications
  2. New: Fill history with the reason of each success or failure, without codes
  3. New: Input boxes are remembered per site or app, which can be set to fill automatically, fill only the tapped box, or copy only
  4. New: After a wrong fill, type the code into the right box and it will be used from then on
  5. New: Support segmented codes such as 123-456
  6. Fix: View ids were not requested, so browser addresses could not be read
  7. Change: Input boxes remembered by 1.9.0 need to be typed once more
- 27.01.01 v1.9.0
  1. New: Remember the input box chosen by the user
  2. New: Create a rule from a pasted SMS
  3. Optimize: Fill as soon as the page changes, receive no accessibility events when idle
  4. Fix: Old notifications copied the newest code, second code from the same sender was ignored, SMS notifications were not always blocked
  5. Privacy: Remove Bugly and network permissions, stop logging SMS content and codes
- 20.01.13 v1.8.2
  1. Fix: Rules import/export issue
  2. Change: Show "Copy to Clipboard" option on Android 10
- 19.08.06 v1.8.1
  1. Fix: fix the issue of always showing parsing notification when non-code SMS arrives
- 19.08.06 v1.8.0
  1. Adapt to Android Q, upgrade targetSdk to Android Q
  2. New option: auto cancel SMS code notification within certain time.
  3. Change: migrate to androidx.
  4. Change: beautify some UI.
  5. Optimize: optimize the logic of parsing SMS code.
  6. Fix: fix some logic and display errors.
- 19.03.27 v1.7.3
  1. Optimization: optimize the algorithm of parsing SMS code.
  2. Fix: crash when sharing code rules file.
- 19.03.18 v1.7.2
  1. New: add an option for showing SMS code notification.
  2. Optimization: optimize the algorithm of parsing SMS code.
- 19.03.02 v1.7.1
  1. New：add entry for rating on Cool Market.
  2. Optimization: optimize some functions.
- 19.02.04 v1.7.0 Happy Chinese New Year
  1. Optimization: optimize the algorithm of parsing SMS code.
- 19.01.21 v1.6.5
  1. New: entry for ignoring battery optimization
  2. Remove UMeng analyze
  3. Optimize: adapt navigation bar color
  4. Other bugs fix
- 19.01.05 v1.6.4
  1. Beautify parts of UI
  2. Backup code rule files under /sdcard/Documents/
- 19.01.04 v1.6.3
  1. Adapt dark theme.
  2. Add entry: get alipay red packet
  3. Optimize the Auto-input mode selection and donation process.
  4. Correct the English Copywriting.
- 18.12.26 v1.6.2 the delayed Merry X'mas
  1. Optimization: SMS message details can be shown in code records.
  2. Change: don't exclude the App from recent-apps as default.
  3. Other bugs fix.
- 18.11.29 v1.6.1
  1. Bug fix：code record company parse issue.
- 18.11.21 v1.6.0
  1. New experimental options: block code message notification
  2. New theme color: teal.
- 18.11.17 v1.5.0
  1. Add configurable options: retain SMS code records.
  2. Add App shortcuts.
- 18.10.30 v1.4.2
  1. Bug fix: crash when auto input.
- 18.10.27 v1.4.1
  1. Use v7 preference support library to fix the UI issues.
- 18.10.26 v1.4.0
  1. Upgrade target to Pie, Upgrade gradle build tools, no looger support kitkat(4.4.x).
  2. Add icons for every preference.
  3. Bug fix: cannot delete sms properly.
  4. Remove 'default blue' and use 'pants blue' for the default theme color.
- 18.10.23 v1.3.2
  1. Add configurable options: exclude app from recent apps.
  2. Add configurable options: delete verification sms if it's extracted succeed.
  3. Add configurable options: copy sms code to clipboard.
  4. Add configurable options: start manual focus mode if auto focus failed.
  5. Add more user-friendly tips for settings.
  6. Bug fixes.
- 18.10.03 v1.3.1
  1. Optimize the SMS code rule regex auto-generation.
  2. Company and keywords are case insensitive for code rules.
  3. bug fixes.
- 18.09.30 v1.3.0
  1. New feature: add the support of custom SMS code rules.
  2. Move mark as read to experimental group.
- 18.09.19 v1.2.0
  1. New feature: mark sms as read.
- 18.09.16 v1.1.1
  1. Let "manual focus" to be the default focus mode.
  2. Enhance the ability of auto-input in webview since Android Oreo.
  3. Add the "动态口令" to SMS code keywords.
- 18.09.13 v1.1.0
  1. Merge "auto-input root mode" and "auto-input accessibility mode" into "auto-input mode".
  2. New feature: clear clipboard if auto input succeed (optional).
  3. Fix some bugs and possible problems.
- 18.09.11 v1.0.1
  1. Bug fix
  2. New feature: show version info.
  3. Reorder "debug" category.
- 18.09.07 v1.0.0
  1. The first version transplanted by XposedSmsCode.