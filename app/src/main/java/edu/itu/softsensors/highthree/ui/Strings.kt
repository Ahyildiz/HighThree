package edu.itu.softsensors.highthree.ui

import androidx.compose.runtime.staticCompositionLocalOf
import edu.itu.softsensors.highthree.data.Lang
import edu.itu.softsensors.highthree.vision.BodyPart

/** Main labels in English / Turkish (secondary text stays English for now — noted in README). */
data class Strings(
    val home: String, val track: String, val patients: String, val sessions: String, val settings: String,
    val back: String,
    val activeBodyPart: String, val tracking: String, val notInView: String, val cameraOff: String,
    val visibleParts: String, val exercises: String,
    val guidedCalibration: String, val record: String, val stop: String,
    val cameraAccess: String, val allowCamera: String,
    val underDevelopment: String,
    val prepare: String, val start: String, val retryOnly: String, val inspect: String,
    val results: String, val changePatient: String, val saveCalibration: String, val saveForWhichPatient: String,
    val savedSession: String, val addPatient: String, val createPatient: String, val comparison: String,
    val language: String, val theme: String,
    val zero: String = "Zero (open hand)", val zeroed: String = "Zero set",
    val handCalibration: String = "Hand calibration",
    val handCalibrationHint: String = "Open and fist readings per hand. Guided calibration captures both; Zero on Track sets the open hand.",
    val calOpen: String = "Open", val calFist: String = "Fist",
    val calCustom: String = "own", val calDefault: String = "default", val calReset: String = "Reset",
    val calJointsUsed: String = "joints used",
    val bodyPart: String = "Body part",
    val notCalibrated: String = "Not calibrated", val calibrated: String = "Calibrated",
    val fingers: String = "fingers", val resetAll: String = "Reset both hands",
    // ---- wearable demo · squat
    val wearableDemo: String = "Wearable demo",
    val wearableDemoRow: String = "Wearable demo — Textile knee & hip sensors",
    val wearableDemoTitle: String = "Wearable demo · Squat",
    val seeTextile: String = "See it with a real textile sensor",
    val squatIntro: String = "Textile capacitive sensors on the knee and hip, recorded during squats; the camera angle is the reference.",
    val legSleeve: String = "Textile leg sleeve · 2 sensors · recorded",
    val standUpright: String = "Stand upright", val deepSquat: String = "Deep squat",
    val kneeSensor: String = "Knee sensor", val hipSensor: String = "Hip sensor",
    val knee: String = "Knee", val hip: String = "Hip",
    val sensorCalibrated: String = "Sensor (calibrated)", val cameraMp: String = "Camera (MediaPipe)", val referenceMarkers: String = "Reference (markers)",
    val play: String = "Play", val pause: String = "Pause",
    val saveSession: String = "Save session", val retrySquat: String = "Retry deep squat", val startOver: String = "Start over",
    val squatSession: String = "Squat · textile sensors",
    val steady: String = "steady", val captured: String = "Captured",
    // ---- self-update
    val checkForUpdates: String = "Check for updates", val checking: String = "Checking…",
    val upToDate: String = "Up to date · %s", val updateAvailable: String = "Update %s available",
    val install: String = "Install", val downloading: String = "Downloading %d%%",
    val openingInstaller: String = "Opening the installer…",
    val allowInstalls: String = "Allow installs from High Three, then come back — the update continues.",
    val updateOffline: String = "Could not reach the update server",
    val updateInvalid: String = "Update information is unreadable",
    val updateDownloadFailed: String = "Download failed — try again",
    val updateChecksum: String = "Download was damaged (checksum) — try again",
    val version: String = "Version",
) {
    fun part(p: BodyPart, lang: Lang) = if (lang == Lang.TR) p.labelTr else p.label

    companion object {
        val EN = Strings(
            home = "Home", track = "Track", patients = "Patients", sessions = "Sessions", settings = "Settings",
            back = "Back",
            activeBodyPart = "Active body part", tracking = "Tracking", notInView = "Not in view", cameraOff = "Camera off",
            visibleParts = "Visible parts", exercises = "Exercises",
            guidedCalibration = "Guided calibration", record = "Record", stop = "Stop",
            cameraAccess = "Camera access", allowCamera = "Allow camera",
            underDevelopment = "Under development",
            prepare = "Prepare for calibration", start = "Start", retryOnly = "Retry %s only", inspect = "Inspect",
            results = "Results", changePatient = "Change patient", saveCalibration = "Save calibration",
            saveForWhichPatient = "Save for which patient?",
            savedSession = "Saved session", addPatient = "+ Patient", createPatient = "Create patient", comparison = "Earlier vs latest",
            language = "Language", theme = "Appearance",
        )
        val TR = Strings(
            home = "Ana sayfa", track = "Takip", patients = "Hastalar", sessions = "Seanslar", settings = "Ayarlar",
            back = "Geri",
            activeBodyPart = "Etkin vücut bölgesi", tracking = "Takip ediliyor", notInView = "Görüş dışında", cameraOff = "Kamera kapalı",
            visibleParts = "Görünen bölgeler", exercises = "Egzersizler",
            guidedCalibration = "Rehberli kalibrasyon", record = "Kaydet", stop = "Durdur",
            cameraAccess = "Kamera erişimi", allowCamera = "Kameraya izin ver",
            underDevelopment = "Geliştirme aşamasında",
            prepare = "Kalibrasyona hazırlan", start = "Başla", retryOnly = "Yalnızca %s tekrar", inspect = "İncele",
            results = "Sonuçlar", changePatient = "Hastayı değiştir", saveCalibration = "Kalibrasyonu kaydet",
            saveForWhichPatient = "Hangi hasta için kaydedilsin?",
            savedSession = "Kaydedilen seans", addPatient = "+ Hasta", createPatient = "Hasta oluştur", comparison = "Önceki ve son",
            language = "Dil", theme = "Görünüm",
            zero = "Sıfırla (açık el)", zeroed = "Sıfır ayarlandı",
            handCalibration = "El kalibrasyonu",
            handCalibrationHint = "Her el için açık el ve yumruk değerleri. Rehberli kalibrasyon ikisini de alır; Takip'teki Sıfırla açık eli ayarlar.",
            calOpen = "Açık", calFist = "Yumruk", calCustom = "kişisel", calDefault = "varsayılan", calReset = "Sıfırla",
            calJointsUsed = "eklem kullanılıyor",
            bodyPart = "Vücut bölgesi",
            notCalibrated = "Kalibre edilmedi", calibrated = "Kalibre edildi",
            fingers = "parmak", resetAll = "İki eli sıfırla",
            wearableDemo = "Giyilebilir demo",
            wearableDemoRow = "Giyilebilir demo — Tekstil diz ve kalça sensörleri",
            wearableDemoTitle = "Giyilebilir demo · Çömelme",
            seeTextile = "Gerçek bir tekstil sensörle gör",
            squatIntro = "Diz ve kalçadaki tekstil kapasitif sensörler, çömelme sırasında kaydedildi; referans kamera açısıdır.",
            legSleeve = "Tekstil bacak kılıfı · 2 sensör · kayıt",
            standUpright = "Dik dur", deepSquat = "Derin çömelme",
            kneeSensor = "Diz sensörü", hipSensor = "Kalça sensörü", knee = "Diz", hip = "Kalça",
            sensorCalibrated = "Sensör (kalibre)", cameraMp = "Kamera (MediaPipe)", referenceMarkers = "Referans (işaretçiler)",
            play = "Oynat", pause = "Duraklat",
            saveSession = "Seansı kaydet", retrySquat = "Derin çömelmeyi tekrarla", startOver = "Baştan başla",
            squatSession = "Çömelme · tekstil sensörler",
            steady = "sabit", captured = "Alındı",
            checkForUpdates = "Güncellemeleri denetle", checking = "Denetleniyor…",
            upToDate = "Güncel · %s", updateAvailable = "%s güncellemesi var",
            install = "Yükle", downloading = "İndiriliyor %d%%",
            openingInstaller = "Yükleyici açılıyor…",
            allowInstalls = "High Three'den yüklemeye izin verin, sonra geri dönün — güncelleme devam eder.",
            updateOffline = "Güncelleme sunucusuna ulaşılamadı",
            updateInvalid = "Güncelleme bilgisi okunamadı",
            updateDownloadFailed = "İndirme başarısız — tekrar deneyin",
            updateChecksum = "İndirilen dosya bozuk (sağlama) — tekrar deneyin",
            version = "Sürüm",
        )
        fun of(lang: Lang) = if (lang == Lang.TR) TR else EN
    }
}

val LocalStrings = staticCompositionLocalOf { Strings.EN }
val LocalLang = staticCompositionLocalOf { Lang.EN }
