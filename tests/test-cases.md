# تېست كېيسلىرى (Test Cases) — زېرەك يىغىن `v1.0.0`

| ID | تۈرى | مەقسىتى | ئالدىنقى شەرت | باسقۇچلار | كۈتۈلگەن نەتىجە |
|---|---|---|---|---|---|
| TC-UNIT-01 | يۇنىت | يىغىن كودى ياساش ۋە نورماللاشتۇرۇش | يوق | `generateMeetingCode()` ۋە `normalizeCode(" zrk-48ab ")` نى چاقىرىش | 8 ھەرپلىك `ZRK...` كودى ھاسىل بولىدۇ؛ نورماللاشتۇرۇلغىنى `ZRK48AB` بولىدۇ |
| TC-UNIT-02 | يۇنىت | خاتىرە ھۆججەت يول ھۇجۇمىنى توسۇش | Android Context | `resolveSafeFile("../../etc/passwd.m4a")` ۋە `resolveSafeFile("rec_ZRK123_01.m4a")` نى سىناش | بىرىنچىسى `null` قايتۇرىدۇ؛ ئىككىنچىسى `filesDir/recordings/` ئىچىدە بولىدۇ |
| TC-UNIT-03 | يۇنىت | مەخپىي سۆز سۈزگۈچ (`LocalSecurityLogger`) | Android Context | ئىچىدە Email ۋە `token=abc123` بولغان ئۇچۇرنى خاتىرىلەش | `logs/zerek_yighin.log` دا `[EMAIL_REDACTED]` ۋە `token=[REDACTED]` كۆرۈنىدۇ |
| TC-UNIT-04 | يۇنىت | ئۇيغۇرچە خاتالىق تەرجىمىسى | يوق | `FirebaseFirestoreException(PERMISSION_DENIED)` غا `toUyghurErrorMessage()` چاقىرىش | ساپ ئۇيغۇرچە چۈشىنىشلىك ئۇچۇر قايتىدۇ، خام StackTrace چىقمايدۇ |
| TC-INT-01 | ئىنتېگراتسىيە | كىرىشمىگەن ئىشلەتكۈچىنى چەكلەش | Firestore Emulator (8085) | كىملىكسىز ھالدا `meetings/ZRK100` نى ئوقۇش/يېزىش | `PERMISSION_DENIED` بىلەن رەت قىلىنىدۇ |
| TC-INT-02 | ئىنتېگراتسىيە | 500 كىشىلىك يىغىن ۋە رىياسەتچى ھوقۇقى | Firestore Emulator (8085) | ئىگىسى يىغىن قۇرىدۇ، مېھمان قوشۇلىدۇ، رىياسەتچى مېھماننى جىمىقتۇرىدۇ | بارلىق قانۇنلۇق مەشغۇلات ئۆتىدۇ؛ مېھمان رىياسەتچىنى جىمىقتۇرالمايدۇ |
| TC-SEC-01 | بىخەتەرلىك | خىتاي API/SDK/AI ۋە Telemetry تەكشۈرۈشى | `tests/security/static_audit.py` | بارلىق Kotlin، Gradle ۋە Manifest ھۆججەتلىرىنى ستاتىك سىكانېرلاش | 0 خىلاپلىق، 0 خىتاي مۇلازىمىتى، 0 Analytics SDK، 0 نامسىز كىرىش |
| TC-LOC-01 | يەرلىكلەشتۈرۈش | `LayoutDirection.Rtl` ۋە فونت | Robolectric SDK 36 | `ZerekYighinTheme` ئىچىدە `LocalLayoutDirection` ۋە `app_name` نى ئوقۇش | `LayoutDirection.Rtl` ۋە `زېرەك يىغىن` قايتىدۇ |
| TC-E2E-01 | E2E | كىرىش كۆرۈنمە يۈزى (AuthScreen) | Robolectric SDK 36 | `AuthScreen` نى سىزىپ، `google_sign_in_button` نى تەكشۈرۈش | «گىمەئىل (Google) بىلەن كىرىش» كۇنۇپكىسى ۋە «زېرەك يۇمشاق دېتال گۇرۇپپىسى» كۆرۈنىدۇ |
| TC-E2E-02 | E2E | 500 كىشىلىك قاتناشقۇچى ئىزدەش ۋە پاراڭ | Robolectric SDK 36 | `ParticipantsBottomSheet` ۋە `ChatBottomSheet` دا ئىزدەش ۋە ئۇچۇر يېزىش | ئىزدەش تىزىملىكنى سۈزىدۇ، پاراڭ ئۇچۇرى ئەۋەتىلىدۇ |
