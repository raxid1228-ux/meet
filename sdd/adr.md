# بىناكارلىق قارار خاتىرىسى (ADR) — زېرەك يىغىن

**نەشرى:** `v1.0.0`

---

## ADR-001: Jetpack Compose + Material 3 ۋە يەرلىك ئۇيغۇرچە RTL فونت
* **قارار:** UI ئۈچۈن Jetpack Compose Material 3 ئىشلىتىش، `Noto Sans Arabic` ۋە `Noto Naskh Arabic` فونتلىرىنى `app/src/main/res/font/` غا يەرلىك قاچىلاش ۋە `LocalLayoutDirection = LayoutDirection.Rtl` نى مەجبۇرىي قوللىنىش.
* **سەۋەبى:** سىرتقى Font CDN ياكى Downloadable Fonts تورسىز ياكى چەكلىك مۇھىتتا مەغلۇپ بولۇشى مۇمكىن. يەرلىك `.ttf` فونت ئۇيغۇرچە ھەرپلەرنىڭ ئۈزۈلۈپ قالماسلىقىغا ۋە توردىن قوشۇمچە ئۇلىنىش چىقماسلىقىغا كاپالەتلىك قىلىدۇ.

## ADR-002: گىمەئىل (Google) كىرىش ئۈچۈن Jetpack Credential Manager + Firebase Auth
* **قارار:** `GetSignInWithGoogleOption` ۋە `GetGoogleIdOption` ئىشلىتىش، نامسىز كىرىش (`signInAnonymously`) نى پۈتۈنلەي چەكلەش.
* **سەۋەبى:** ئىشلەتكۈچىنىڭ گىمەئىل ھېساباتى ئارقىلىق بىخەتەر كىرىش تەلىپىگە %100 ئۇيغۇن كېلىدۇ ھەمدە Firestore نىڭ نۆل-ئىشەنچلىك بىخەتەرلىك قائىدىلىرى بىلەن بىۋاسىتە ماسلىشىدۇ.

## ADR-003: 500 كىشىلىك يىغىن ئۈچۈن ئاستى-توپلام (Subcollection) قۇرۇلمىسى ۋە ساپ Android كۆپ ۋاسىتە API لىرى
* **قارار:** 500 قاتناشقۇچى ئۈچۈن Firestore دا `/meetings/{id}/participants/{uid}` ئاستى-توپلىمى ئىشلىتىش؛ سىن ئۈچۈن AndroidX **CameraX**، ئاۋاز ئۈچۈن **AudioRecord**، ئېكران ئورتاقلىشىش ئۈچۈن **MediaProjection**، خاتىرىلەش ئۈچۈن **MediaRecorder** ئىشلىتىش.
* **سەۋەبى:** Agora/Zego قاتارلىق خىتاي RTC شىركەتلىرىنىڭ SDK لىرى قىزىل سىزىق بويىچە چەكلەنگەن. رەسمىي AndroidX ۋە Android SDK كۆپ ۋاسىتە API لىرى %100 پاكىز، Google Play قائىدىسىگە ئۇيغۇن ۋە تەكشۈرۈلگەن.

## ADR-004: يەرلىك خاتىرىلەش (Local Recording & Structured Logging)
* **قارار:** يىغىن ئاۋاز/سىن خاتىرىلىرىنى ئۈسكۈنىنىڭ `filesDir/recordings/` ئىچىدە، قۇرۇلمىلىق خاتىرىلەرنى `filesDir/logs/` ئىچىدە ساقلاش.
* **سەۋەبى:** كەڭ ساقلىغۇچ رۇخسىتى (`READ_EXTERNAL_STORAGE`) تەلەپ قىلماي Google Play قائىدىسىگە ئۇيغۇن مەخپىيەتلىكنى قوغدايدۇ.
