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
        )
        fun of(lang: Lang) = if (lang == Lang.TR) TR else EN
    }
}

val LocalStrings = staticCompositionLocalOf { Strings.EN }
val LocalLang = staticCompositionLocalOf { Lang.EN }
