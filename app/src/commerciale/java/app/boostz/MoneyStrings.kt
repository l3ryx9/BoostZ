package app.boostz

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.boostz.audio.EqEngine

/** Textes des achats et publicités : édition commerciale seulement. Même ordre de langues que [Lang]. */
enum class M {
    FREE_ONE, PREMIUM, PR_SUB, PR_NO_ADS, PR_STUDIO, PR_PROFILES,
    PR_BUY, PR_RESTORE, PR_OWNED, PR_REWARD, PR_TEMP, PR_UNAVAILABLE,
    PR_ERROR, PR_PENDING, PR_RESTORED, PR_NOTHING, PRIVACY, UNLOCK
}

object MoneyTexts {
    private val T: Map<M, Array<String>> = mapOf(
        M.FREE_ONE to arrayOf("Version gratuite : 1 profil. Premium : illimité.", "Free: 1 profile. Premium: unlimited.", "Gratis: 1 perfil. Premium: ilimitados.", "Бесплатно: 1 профиль. Premium: без ограничений.", "免费版：1 个配置。高级版：无限。", "Gratis: 1 profilo. Premium: illimitati.", "Kostenlos: 1 Profil. Premium: unbegrenzt.", "Grátis: 1 perfil. Premium: ilimitados."),
        M.PREMIUM to arrayOf("BoostZ Premium", "BoostZ Premium", "BoostZ Premium", "BoostZ Premium", "BoostZ 高级版", "BoostZ Premium", "BoostZ Premium", "BoostZ Premium"),
        M.PR_SUB to arrayOf("Achat unique, à vie", "One-time purchase, lifetime", "Compra única, de por vida", "Разовая покупка навсегда", "一次购买，永久使用", "Acquisto unico, a vita", "Einmalkauf, dauerhaft", "Compra única, vitalícia"),
        M.PR_NO_ADS to arrayOf("Aucune publicité", "No ads", "Sin anuncios", "Без рекламы", "无广告", "Nessuna pubblicità", "Keine Werbung", "Sem anúncios"),
        M.PR_STUDIO to arrayOf("Tous les modules BoostZ Studio", "All BoostZ Studio modules", "Todos los módulos de BoostZ Studio", "Все модули BoostZ Studio", "全部 BoostZ Studio 模块", "Tutti i moduli BoostZ Studio", "Alle BoostZ-Studio-Module", "Todos os módulos do BoostZ Studio"),
        M.PR_PROFILES to arrayOf("Profils personnalisés illimités", "Unlimited custom profiles", "Perfiles personalizados ilimitados", "Профили без ограничений", "无限自定义配置", "Profili personalizzati illimitati", "Unbegrenzte eigene Profile", "Perfis personalizados ilimitados"),
        M.PR_BUY to arrayOf("Obtenir Premium", "Get Premium", "Obtener Premium", "Купить Premium", "获取高级版", "Ottieni Premium", "Premium holen", "Obter Premium"),
        M.PR_RESTORE to arrayOf("Restaurer mes achats", "Restore purchases", "Restaurar compras", "Восстановить покупки", "恢复购买", "Ripristina acquisti", "Käufe wiederherstellen", "Restaurar compras"),
        M.PR_OWNED to arrayOf("Premium actif. Merci !", "Premium active. Thank you!", "Premium activo. ¡Gracias!", "Premium активен. Спасибо!", "高级版已启用，谢谢！", "Premium attivo. Grazie!", "Premium aktiv. Danke!", "Premium ativo. Obrigado!"),
        M.PR_REWARD to arrayOf("Voir une vidéo : 1 h d'accès", "Watch a video: 1 h access", "Ver un vídeo: 1 h de acceso", "Видео за 1 ч доступа", "观看视频：解锁 1 小时", "Guarda un video: 1 h di accesso", "Video ansehen: 1 Std. Zugang", "Ver um vídeo: 1 h de acesso"),
        M.PR_TEMP to arrayOf("Accès temporaire actif", "Temporary access active", "Acceso temporal activo", "Временный доступ активен", "临时访问已启用", "Accesso temporaneo attivo", "Zeitlich begrenzter Zugang aktiv", "Acesso temporário ativo"),
        M.PR_UNAVAILABLE to arrayOf("Boutique indisponible. Installez l'application depuis Google Play et vérifiez la connexion.", "Store unavailable. Install the app from Google Play and check your connection.", "Tienda no disponible. Instale la app desde Google Play y revise la conexión.", "Магазин недоступен. Установите из Google Play и проверьте сеть.", "商店不可用。请从 Google Play 安装并检查网络。", "Store non disponibile. Installa l'app da Google Play e controlla la connessione.", "Store nicht verfügbar. App aus Google Play installieren und Verbindung prüfen.", "Loja indisponível. Instale pelo Google Play e verifique a conexão."),
        M.PR_ERROR to arrayOf("L'opération a échoué. Réessayez.", "The operation failed. Try again.", "La operación falló. Inténtelo de nuevo.", "Ошибка. Повторите попытку.", "操作失败，请重试。", "Operazione non riuscita. Riprova.", "Vorgang fehlgeschlagen. Bitte erneut versuchen.", "A operação falhou. Tente novamente."),
        M.PR_PENDING to arrayOf("Paiement en attente de validation.", "Payment pending approval.", "Pago pendiente de validación.", "Платёж ожидает подтверждения.", "付款待确认。", "Pagamento in attesa di conferma.", "Zahlung wird noch bestätigt.", "Pagamento aguardando confirmação."),
        M.PR_RESTORED to arrayOf("Achat restauré.", "Purchase restored.", "Compra restaurada.", "Покупка восстановлена.", "已恢复购买。", "Acquisto ripristinato.", "Kauf wiederhergestellt.", "Compra restaurada."),
        M.PR_NOTHING to arrayOf("Aucun achat à restaurer.", "No purchase to restore.", "No hay compras que restaurar.", "Нет покупок для восстановления.", "没有可恢复的购买。", "Nessun acquisto da ripristinare.", "Kein Kauf wiederherzustellen.", "Nenhuma compra para restaurar."),
        M.PRIVACY to arrayOf("Choix publicitaires (RGPD)", "Ad privacy choices", "Opciones de privacidad de anuncios", "Настройки конфиденциальности рекламы", "广告隐私选项", "Scelte privacy pubblicità", "Datenschutz für Werbung", "Privacidade de anúncios"),
        M.UNLOCK to arrayOf("Module Premium", "Premium module", "Módulo Premium", "Модуль Premium", "高级模块", "Modulo Premium", "Premium-Modul", "Módulo Premium")
    )

    fun get(k: M, lang: Lang): String = T.getValue(k)[lang.ordinal]
}

@Composable
fun tr(k: M): String {
    val st by EqEngine.settings.collectAsStateWithLifecycle()
    return MoneyTexts.get(k, I18n.resolve(st.lang))
}
