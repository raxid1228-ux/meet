# تېخنىكىلىق لايىھە ھۆججىتى (Technical Specification) — زېرەك يىغىن

**نەشرى:** `v1.0.0`  
**تەۋەلىكى:** زېرەك يۇمشاق دېتال گۇرۇپپىسى (UyghurAI)

---

## 1. سىستېما قۇرۇلمىسى (Architecture)
بۇ ئەپ **MVVM + Clean Repository** قۇرۇلمىسىدا يېزىلىدۇ:

* **UI قەۋىتى (`com.example.ui.*`):** Jetpack Compose + Material 3، تولۇق RTL (`LocalLayoutDirection provides LayoutDirection.Rtl`).
  * `AuthScreen`: گىمەئىل بىلەن كىرىش (`CredentialManager` + `GetSignInWithGoogleOption`).
  * `HomeScreen`: يىغىن ئېچىش، كود بىلەن قوشۇلۇش، يېقىنقى يىغىنلار ۋە خاتىرىلەر يورۇقلۇقى.
  * `MeetingRoomScreen`: CameraX سىن كۆرۈنۈشى، 500 كىشىلىك قاتناشقۇچى تورى ۋە تىزىملىكى، ئاۋاز كۈچى ئۆلچىگۈچ، ئېكران ئورتاقلىشىش ھالىتى، يىغىن خاتىرىلەش كۇنۇپكىسى، پاراڭلىشىش تاختىسى، رىياسەتچى باشقۇرۇش تاختىسى.
  * `RecordingsScreen`: يەرلىك ساقلانغان يىغىن خاتىرىلىرىنى كۆرۈش، قويۇش، ئۆچۈرۈش ۋە ھەمبەھرىلەش.
* **State & ViewModel قەۋىتى (`com.example.viewmodel.*`):**
  * `MeetingListViewModel`: ئىشلەتكۈچىنىڭ يىغىنلىرىنى كۆزىتىش، يېڭى يىغىن قۇرۇش ۋە كود بىلەن قوشۇلۇش.
  * `ActiveMeetingViewModel`: قاتناشقۇچىلار، پاراڭلىشىش ئۇچۇرلىرى، WebRTC/ICE سىگناللىرى، ئاۋاز-سىن ھالىتى، ئېكران ئورتاقلىشىش ۋە خاتىرىلەش ھالىتىنى باشقۇرۇش.
* **سانلىق مەلۇمات قەۋىتى (`com.example.data.*`):**
  * `MeetingRepository`: Cloud Firestore (خاس سانلىق مەلۇمات ئامبىرى ID: `R.string.firestore_database_id`) ئارقىلىق يىغىن ئۆيلىرى، 500 كىشىلىك قاتناشقۇچىلار ئاستى-توپلىمى، ئۇچۇرلار ۋە سىگناللارنى ماسقەدەملەش.
  * `LocalRecordingManager`: Android `MediaRecorder` / `MediaPlayer` ئارقىلىق ئۈسكۈنىنىڭ خۇسۇسىي `filesDir/recordings/` مۇندەرىجىسىدە `.m4a` / `.mp4` خاتىرىلەش ۋە قويۇش.
  * `LocalSecurityLogger`: `filesDir/logs/zerek_yighin.log` غا ئىشلەتكۈچىنىڭ شەخسىي ئۇچۇرىنى (email, token, key) سۈزۈپ قۇرۇلمىلىق خاتىرىلەش.
* **مۇلازىمەت قەۋىتى (`com.example.service.*`):**
  * `MeetingForegroundService`: Android 14+ ئۈچۈن `foregroundServiceType="camera|microphone|mediaProjection"` بىلەن بىخەتەر يىغىن ۋە ئېكران ئورتاقلىشىش مۇلازىمىتى.

## 2. Firestore سانلىق مەلۇمات قۇرۇلمىسى (500 كىشىلىك كېڭەيمىچان مودېل)
500 قاتناشقۇچى Firestore نىڭ 1MB لىق ھۆججەت چېكىدىن ئېشىپ كەتمەسلىكى ئۈچۈن، بارلىق قاتناشقۇچىلار ۋە ئۇچۇرلار **ئاستى-توپلام (Subcollections)** قىلىپ لايىھەلەندى:

* `/meetings/{meetingId}`
  * `hostUid`, `hostName`, `title`, `meetingCode` (6 ھەرپلىك كود), `status` (`"active"` | `"ended"`), `maxParticipants` (500), `participantCount`, `screenSharingUid`, `screenSharingName`, `recordingActive`, `createdAt`, `updatedAt`
* `/meetings/{meetingId}/participants/{participantUid}`
  * `uid`, `displayName`, `photoUrl`, `role` (`"host"` | `"participant"`), `audioEnabled`, `videoEnabled`, `screenSharing`, `handRaised`, `joinedAt`, `updatedAt`
* `/meetings/{meetingId}/messages/{messageId}`
  * `senderUid`, `senderName`, `text`, `createdAt`
* `/users/{userId}/recordings/{recordingId}`
  * `userId`, `meetingId`, `meetingTitle`, `fileName`, `durationSeconds`, `fileSizeBytes`, `createdAt`

## 3. بىخەتەرلىك مودېلى (Threat Model)
| تەھدىت | قوغداش تەدبىرى |
|---|---|
| خىتاي API / SDK / AI خەتىرى | پەقەت Google AndroidX، Firebase، Coil/Retrofit قاتارلىق تەكشۈرۈلگەن ئوچۇق مەنبەلىك كۇتۇپخانىلار ئىشلىتىلىدۇ. ستاتىك تەكشۈرۈش بىلەن دەلىللىنىدۇ. |
| سىرتقا ئۇچۇر ئوغرىلاش | Telemetry/Analytics SDK لىرى قوشۇلمايدۇ؛ بارلىق خاتىرىلەر پەقەت يەرلىك `filesDir/logs/` تا ساقلىنىدۇ. |
| Firestore رۇخسەتسىز زىيارەت | Zero-Trust `firestore.rules`، بارلىق ئوقۇش-يېزىش `request.auth != null`، `isValidId()`، `isValid[Entity]()` ۋە `affectedKeys().hasOnly()` بىلەن قوغدىلىدۇ. |
| يول ھۇجۇمى (Path Traversal) | يەرلىك خاتىرە ھۆججەت ئىسمى پەقەت ئاق تىزىملىك (`^[a-zA-Z0-9_\\-]+\\.(m4a|mp4)$`) بىلەن تەكشۈرۈلۈپ `canonicalPath` ئىچىدە چەكلىنىدۇ. |
| تۇيۇقسىز ئۆچۈپ قېلىش | بارلىق كۆپ ۋاسىتە (CameraX, AudioRecord, MediaProjection, MediaRecorder) ۋە Firestore چاقىرىقلىرى `try/catch` بىلەن قاپلىنىپ ئۇيغۇرچە خاتالىق كۆرسىتىلىدۇ. |
