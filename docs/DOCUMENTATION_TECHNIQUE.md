# Documentation technique : BoostZ 2.2

## 1. Organisation

```
app/src/main/java/app/boostz/
  Strings.kt            Langues et textes (8 langues), sans dépendance Android
  I18n.kt               Accès aux textes depuis Compose et le service
  audio/
    Dsp.kt              Tous les calculs audio (testables sans téléphone)
    EqEngine.kt         Envoie ces calculs aux effets Android, gère les sessions
    Models.kt, Store.kt État, réglages, profils, sauvegarde
    Devices.kt          Sortie audio active (haut-parleur, filaire, USB, Bluetooth)
    Analyzer.kt         Visualizer : affichage (FFT) et écoute continue pour l'IA
    Spectrum.kt         FFT Android vers 32 bandes
    SmartSound.kt       8 profils prédéfinis
  ai/                   BoostZ AI Sound : réseau de neurones, capture, réglages
  hearing/              Indice d'écoute, alertes, pauses, calibration (extension)
  money/                Premium.kt (Play Billing), Ads.kt (AdMob + UMP), PurchaseVerifier.kt
  service/              Service de premier plan, démarrage, sessions des lecteurs
  ui/                   Écrans Compose
app/src/test/           Tests unitaires, lancés à chaque build GitHub
```

## 2. Chaîne audio

Android 9 et plus (`DynamicsProcessing`) :

```
gain d'entrée -> moteur de basses (4 bandes) -> compresseur (3 bandes)
              -> égaliseur (10 bandes) -> limiteur par canal
```

Autres effets : `PresetReverb`, `Virtualizer`. Sur Android 6 à 8.1, ou si l'appareil refuse `DynamicsProcessing`, repli sur `Equalizer`, `BassBoost` et `LoudnessEnhancer` : sans compresseur, normaliseur, limiteur, équilibre ni stéréo large.

### Pourquoi le limiteur « propre » est à -8 dB

Le code source d'Android (`DPFrequency.cpp`) montre que le limiteur :

- mesure l'énergie moyenne d'un bloc, pas les crêtes ;
- applique le `postGain` après la limitation, sans écrêtage contrôlé.

L'ancien réglage (gain après limiteur) saturait donc forcément. Résultats d'une simulation de cet algorithme, sur un signal de synthèse imitant une musique (ce n'est pas une mesure sur téléphone) :

| Réglage | Source | Échantillons écrêtés | Gain réel |
|---|---|---|---|
| Origine, +15 dB | forte (-14 dBFS) | 36 % | +11,4 dB |
| Origine, +30 dB | forte (-14 dBFS) | 87 % | +13,6 dB |
| **Propre, +15 dB** | forte (-14 dBFS) | **0,16 %** | +5,4 dB |
| Origine, +15 dB | faible (-24 dBFS) | 0,5 % | +15,0 dB |
| Origine, +30 dB | faible (-24 dBFS) | 60 % | +22,6 dB |
| **Propre, +15 dB** | faible (-24 dBFS) | **0 %** | +13,6 dB |

Compromis : le mode propre est moins fort sur une musique déjà forte. L'utilisateur retrouve le comportement d'origine en désactivant « Boost propre ».

**Changer les valeurs par défaut** : dans `Models.kt`, `Settings.highBoost = true` (plage +30 dB d'office) et `EqState.cleanBoost = false` (boost d'origine). Pensez aussi aux valeurs de repli de `settingsFromJson` et `eqStateFromJson`.

Sans boost, le seuil remonte à -2 dB : le limiteur est alors transparent.

### Avant / Après

`EqEngine.setBypass(true)` garde la chaîne en place avec des valeurs neutres (`Dsp.NEUTRAL`), puis revient seul au bout de 10 secondes.

### Compresseur « désactivé »

Android traite les bandes du compresseur même marquées comme désactivées. BoostZ envoie donc des valeurs neutres (ratio 1:1, gain nul).

## 3. Effets sur les autres applications

Android n'offre aucune garantie. Trois modes, au choix dans Studio > Compatibilité :

| Mode | Fonctionnement | Limite |
|---|---|---|
| Automatique | Sessions annoncées par les lecteurs, sinon session 0 | Si un lecteur est annoncé, les applications non annoncées ne sont pas traitées |
| Global seul | Session 0 (mix de sortie) | Obsolète selon Google, ignorée par certains fabricants |
| Lecteurs seuls | Sessions annoncées uniquement | Rien si le lecteur ne s'annonce pas |

- L'annonce (`ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION`) dépend de chaque application. Les lecteurs musicaux le font souvent, les applications vidéo et les jeux rarement : pour ceux-là, essayer « Global seul ».
- Un lecteur arrêté de force peut laisser une session fantôme : menu > Relancer le moteur.
- Contrairement à un lecteur, BoostZ ne prend pas le focus audio : appels et notifications ne sont pas perturbés.
- Le service vérifie toutes les 5 s que les effets répondent et les recrée si besoin (au plus toutes les 30 s). Ils sont aussi recréés à chaque changement de sortie audio.

### Réverbération
Android ne raccorde la réverbération qu'aux lecteurs qui s'annoncent. En mode global, elle n'a pas d'effet, et l'application le dit.

## 3 bis. Compatibilité

| Téléphone | Ce qui fonctionne |
|---|---|
| Android 9 et plus | Tout, selon le fabricant et le lecteur |
| Android 6 à 8.1 | Boost, basses, égaliseur (nombre de bandes du téléphone), surround, analyseur, IA. Pas de limiteur, d'équilibre, de stéréo large ni de compression |
| Sans services Google (certains Huawei) | Tout le son. Ni achat, ni publicité |
| Android 5.1 et plus anciens | Non pris en charge : AdMob exige Android 6 |

- Android 6 couvre 99,7 % des appareils actifs (données Google d'octobre 2026).
- Effets : si l'appareil refuse trois fois de suite les réglages de `DynamicsProcessing`, BoostZ passe aux effets classiques pendant dix minutes.
- Écrans : colonne de 640 dp maximum, molettes côte à côte en paysage et sur tablette, en-tête réduit sous 360 dp, encoches prises en compte, texte agrandi limité seulement là où la place est fixe.
- Arrière-plan : le module Compatibilité signale l'économie de batterie et ouvre le bon réglage.
- Téléphones lents : l'IA espace ses écoutes pour ne pas dépasser environ 5 % du processeur.
- **Pages mémoire de 16 Ko** : l'application n'a pas de code natif propre, mais Compose en embarque un peu. Le workflow Compatibilité vérifie l'APK. En cas d'alerte, ajouter `implementation("androidx.graphics:graphics-path:1.1.0")` dans `app/build.gradle.kts`.
- Diagnostic : Studio > Compatibilité > Partager le diagnostic. Utile pour vos testeurs.

## 4. Protection auditive

L'indice (0 à 100) combine volume système, boost et niveau numérique. **Ce n'est pas une mesure en dB SPL.** Il est volontairement prudent : le signal analysé peut relever l'estimation, jamais l'abaisser.

- Fonctionne sans autorisation et en Bluetooth. Notifications réservées aux casques et sorties Bluetooth.
- Alertes en arrière-plan seulement si le moteur est allumé (service actif).
- Vraie mesure acoustique : implémenter `AcousticCalibration` avec des décalages mesurés au sonomètre pour chaque couple téléphone + casque.

## 5. Analyseur

`Visualizer` exige `RECORD_AUDIO`. BoostZ n'enregistre pas le micro et n'envoie rien. L'affichage s'arrête dès que l'écran n'est plus visible ; l'IA automatique n'écoute qu'une seconde de temps en temps. Les contenus protégés et certains appareils ne fournissent aucun signal.

## 6. BoostZ AI Sound

Une vraie IA : le réseau de neurones **YAMNet** (Google, licence Apache 2.0), entraîné sur AudioSet, qui reconnaît 521 types de sons. Il tourne sur le téléphone, sans Internet.

```
Visualizer (son joué, jamais le micro)
  -> Stitcher   : met bout à bout les captures de 21 ms pour refaire 1 s de son continu
  -> Signal     : conversion en 16 kHz, niveau normalisé
  -> YamNet     : réseau de neurones (28 couches, calcul 8 bits, Kotlin pur)
  -> ContentReader : 521 étiquettes regroupées en 9 familles
  -> AiTuner    : mélange des réglages selon les parts de chaque famille
```

- **Ce que fait l'IA, ce qu'elle ne fait pas.** Le réseau reconnaît le contenu. Les réglages associés à chaque famille sont choisis à la main (`AiTuner.TARGETS`) : c'est là qu'on ajuste le rendu. Le volume, l'équilibre et le limiteur ne sont jamais modifiés.
- **Sans bibliothèque native** : `assets/yamnet.bin` (3,8 Mo) est lu par `YamNet.kt`. Rien à mettre à jour pour les nouvelles architectures Android. Conversion reproductible avec `tools/export_yamnet.py`.
- **Volume faible** : si la capture est trop basse pour 8 bits, l'analyseur passe dans le mode amplifié d'Android et recommence.
- **IA automatique** : 1 seconde d'écoute toutes les 12 secondes, seulement si du son joue et que le moteur est allumé. Les analyses sont lissées pour éviter les sauts. Toute modification manuelle du son la désactive.
- **Arrière-plan** : Android vérifie l'autorisation à l'ouverture de l'analyseur. Il faut donc l'activer avec BoostZ à l'écran ; il est ensuite gardé ouvert. Ce comportement est à confirmer sur téléphone, car il peut varier selon le fabricant.
- **Doute** : si aucun genre ne ressort, l'IA répond « Musique » et applique un réglage doux.

Pour aller plus loin : remplacer `AiTuner.TARGETS` par un petit modèle entraîné sur les préférences d'auditeurs (il faut collecter ces données avec leur accord).

## 7. Monétisation

### Premium
- Produit intégré (non-abonnement) à créer dans la Play Console : **`boostz_premium_lifetime`**, 3,99 € en France, prix par pays gérés par Google.
- Le prix affiché vient de Google Play, jamais du code.
- Achat vérifié à chaque ouverture. Un remboursement avec révocation retire le Premium. Hors ligne, le dernier état connu est conservé.
- `PLAY_LICENSE_KEY` (facultatif) active la vérification locale de signature. Une vérification sur serveur serait plus sûre contre le piratage ; elle n'est pas incluse.
- L'achat ne fonctionne que dans une version installée depuis Google Play (piste de test interne comprise).

### Publicités
- Identifiants de **test Google** par défaut. Mettez les vôtres dans `gradle.properties` ou les secrets GitHub : `ADMOB_APP_ID`, `ADMOB_BANNER_ID`, `ADMOB_INTERSTITIAL_ID`, `ADMOB_REWARDED_ID`.
- Consentement UMP demandé avant tout chargement : créez le message RGPD dans la console AdMob.
- Interstitiel : seulement en quittant un module du Studio, pas les 2 premières fois, puis 4 minutes d'écart minimum. Jamais sur un réglage, ni sur la protection auditive.
- Vidéo récompensée facultative : 1 h d'accès Premium.

## 8. Avant la publication

1. **Clé de signature stable** : secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Le workflow produit alors aussi le fichier `.aab`. Conservez une copie de la clé.
2. Politique de confidentialité en ligne (obligatoire : micro et publicité).
3. Play Console : déclarer les publicités, la sécurité des données et le service de premier plan `specialUse`.
4. Remplacer les identifiants AdMob de test.
5. Faire relire les traductions par des locuteurs natifs.
