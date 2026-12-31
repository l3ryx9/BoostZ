# Documentation technique : BoostZ 2.5

## 1. Organisation

```
app/src/main/java/app/boostz/
  Strings.kt            Langues et textes (8 langues), sans dépendance Android
  I18n.kt               Accès aux textes depuis Compose et le service
  audio/
    Dsp.kt              Tous les calculs audio (testables sans téléphone)
    EqEngine.kt         Envoie ces calculs aux effets Android, gère les sessions
    Models.kt, Store.kt État, réglages, profils, sauvegarde
    EffectHealth.kt     Santé des effets et rythme des réparations (testables)
    ProfileBook.kt      Règles des profils : noms, doublons, import (testables)
    Pacing.kt           Application régulière des réglages pendant un geste
    Devices.kt          Sortie audio active (haut-parleur, filaire, USB, Bluetooth)
    Analyzer.kt         Visualizer : affichage (FFT) et écoute continue pour l'IA
    Spectrum.kt         FFT Android vers 32 bandes
    SmartSound.kt       8 profils prédéfinis
    Spatial.kt          Son 3D : ambiances et rotation (calculs)
  ai/                   BoostZ AI Sound : réseau de neurones, capture, réglages
  hearing/              Indice d'écoute, avertissements, pauses, calibration (extension)
  service/              Service de premier plan, démarrage, sessions des lecteurs
  ui/                   Écrans Compose
app/src/libre/          Édition libre : prises vides à la place des achats et publicités
app/src/commerciale/    Édition commerciale : Premium (Play Billing), publicités (AdMob + UMP), leurs textes
app/src/test/           Tests unitaires, lancés à chaque build GitHub
app/src/testCommerciale/ Tests propres à l'édition commerciale
```

## 2. Chaîne audio

Android 9 et plus (`DynamicsProcessing`) :

```
gain d'entrée -> moteur de basses (4 bandes) -> compresseur (3 bandes, dont protection des basses)
              -> égaliseur + son 3D (10 bandes par oreille) -> limiteur par canal
```

Autres effets : `PresetReverb`, `Virtualizer`. Sur Android 6 à 8.1, ou si l'appareil refuse `DynamicsProcessing`, repli sur `Equalizer`, `BassBoost` et `LoudnessEnhancer` : sans compresseur, normaliseur, limiteur, équilibre ni stéréo large.

### +30 dB sur les deux molettes, limiteur désactivé par défaut

Un son numérique ne peut pas dépasser un niveau maximal : au-delà, les crêtes sont coupées net (écrêtage) et le son grésille. Simulation de l'algorithme d'Android sur 5 morceaux réels déjà forts (-14 dBFS). Ce n'est pas une mesure sur téléphone :

| Volume / basses | Limiteur désactivé : niveau global | Écrêtage | Limiteur activé : niveau global | Écrêtage |
|---|---|---|---|---|
| +10 / 0 dB | +7,7 dB | 10 % | non simulé | |
| +15 / 0 dB | +9,9 dB | 26 % | non simulé | |
| +30 / 0 dB | +12,6 dB | 68 % | +7,6 dB | 6 % |
| 0 / +15 dB | +6,8 dB | 10 % | non simulé | |
| 0 / +30 dB | +11,3 dB | 47 % | +4,3 dB | 0,4 % |

- **Limiteur désactivé** (`EqState.limiter = false`) : tout le gain est appliqué, sans protection des basses. Plus fort, mais saturé dès +10 dB sur une musique forte.
- **Limiteur activé** (Égaliseur > Volume et saturation) : gain placé avant le limiteur (`Boost propre`), qui mesure l'énergie moyenne d'un bloc et non les crêtes. Seuil de -2 dB sans boost, -7 dB jusqu'à +15 dB, puis -4 dB à +30 dB. Une protection retient aussi la bande sous 160 Hz : sans elle, le limiteur ferait baisser le reste de la musique de 7 à 14 dB à +30 dB de basses.
- « Boost propre » désactivé : gain après le limiteur, plus fort mais nettement saturé.
- Android 6 à 8.1 : pas de limiteur, et le gain réel des basses dépend des effets du téléphone.

### Avant / Après

`EqEngine.setBypass(true)` garde la chaîne en place avec des valeurs neutres (`Dsp.NEUTRAL`), puis revient seul au bout de 10 secondes.

### Compresseur « désactivé »

Android traite les bandes du compresseur même marquées comme désactivées. BoostZ envoie donc des valeurs neutres (ratio 1:1, gain nul).

### Son 3D

Trois couches (`Spatial.kt`) :

1. L'effet `Virtualizer` d'Android, s'il existe : c'est lui qui élargit vraiment, en mélangeant les canaux. Rendu binaural au casque, transaural sur haut-parleurs.
2. Un timbre différent pour chaque oreille au-dessus de 350 Hz, selon l'ambiance (Musique, Concert, Cinéma, Jeu). Les graves restent centrés.
3. La **rotation 8D**, en option : la source tourne en 6 à 30 s. L'oreille opposée perd 2 dB dans le grave et jusqu'à 16 dB dans l'aigu, comme avec une vraie tête. Un pas toutes les 100 ms, seulement si du son joue.

Limite : Android ne permet pas à une application de décaler le son d'une oreille à l'autre dans le temps ni d'appliquer une mesure de tête (HRTF) au son des autres applications. Les couches 2 et 3 exigent Android 9.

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
- Le service vérifie toutes les 5 s que les effets sont activés **et** sous notre contrôle. Après deux contrôles défectueux de suite, seuls les effets touchés sont recréés.
- Les réparations s'espacent (30 s, puis le double à chaque fois, 10 min au plus) et s'arrêtent après six échecs : deux égaliseurs ne se reprennent pas la main sans fin. Le compteur repart à zéro après deux minutes de bon fonctionnement, un changement de sortie audio, un nouveau lecteur, ou une action de l'utilisateur.
- Quand une autre application rend le contrôle, tous les réglages sont renvoyés : elle a pu les modifier.
- Les effets sont aussi recréés à chaque changement de sortie audio.

### Sorties audio

| Sortie annoncée par Android | Groupe | Traitée comme un casque |
|---|---|---|
| Casque ou écouteurs filaires | Filaire | Oui |
| Casque USB | USB | Oui |
| Appareil USB générique (DAC, carte son) | USB | Non : il peut alimenter un casque ou des enceintes |
| Bluetooth classique | Bluetooth | Oui, par prudence : Android ne distingue pas casque et enceinte |
| Casque Bluetooth LE, aide auditive | Bluetooth | Oui |
| Enceinte Bluetooth LE | Bluetooth | Non |

Avant Android 8, un casque USB est annoncé comme appareil USB générique.

### Réverbération
Android ne raccorde la réverbération qu'aux lecteurs qui s'annoncent. En mode global, elle n'a pas d'effet, et l'application le dit.

## 3 bis. Compatibilité

| Téléphone | Ce qui fonctionne |
|---|---|
| Android 9 et plus | Tout, selon le fabricant et le lecteur |
| Android 6 à 8.1 | Boost, basses, égaliseur (nombre de bandes du téléphone), surround, analyseur, IA. Pas de limiteur, d'équilibre, de stéréo large ni de compression |
| Sans services Google (certains Huawei) | Tout |
| Android 5.1 et plus anciens | Non pris en charge |

- Android 6 couvre 99,7 % des appareils actifs (données Google d'octobre 2026).
- Effets : si l'appareil refuse trois fois de suite les réglages de `DynamicsProcessing`, BoostZ passe aux effets classiques pendant dix minutes.
- Écrans : colonne de 640 dp maximum, molettes côte à côte en paysage et sur tablette, en-tête réduit sous 360 dp, encoches prises en compte, texte agrandi limité seulement là où la place est fixe.
- Arrière-plan : le module Compatibilité signale l'économie de batterie et ouvre le bon réglage.
- Téléphones lents : l'IA espace ses écoutes pour ne pas dépasser environ 5 % du processeur.
- **Pages mémoire de 16 Ko** : l'application n'a pas de code natif propre, mais Compose en embarque un peu. Le workflow Compatibilité vérifie l'APK. En cas d'alerte, ajouter `implementation("androidx.graphics:graphics-path:1.1.0")` dans `app/build.gradle.kts`.
- Batterie : au repos, l'accueil n'a aucune animation. Le halo d'une molette ne pulse que pendant qu'on la tourne.
- Diagnostic : Studio > Compatibilité > Partager le diagnostic. Utile pour vos testeurs.

## 4. Protection auditive

### Avertissement « trop fort »

`BoostWarning` avertit une fois par palier : volume au-dessus de +15 dB ou basses au-dessus de +20 dB (orange), volume à +24 dB ou basses à +27 dB (rouge). Limiteur désactivé (par défaut), le son réel est plus fort : les paliers sont 5 dB plus bas, soit +10 et +15 dB (orange), +19 et +22 dB (rouge). Il faut redescendre de 3 dB sous le palier pour être averti de nouveau.

- BoostZ à l'écran : une fenêtre descend du haut, avec « Baisser » (ramène juste sous le palier orange) et « OK ». Elle disparaît après 12 s.
- BoostZ en arrière-plan : notification prioritaire avec le même bouton. Android peut la rendre discrète si l'utilisateur a changé ses réglages, et rien ne s'affiche sans l'autorisation de notification.
- Les alertes d'écoute et les pauses utilisent le même affichage. Tout se coupe dans Studio > Protection auditive.

### Indice d'écoute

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
  -> ContentReader : étiquettes regroupées en 16 familles
  -> SongAverage   : moyenne du morceau, remise à zéro au titre suivant
  -> Tone          : équilibre mesuré du morceau, par octave
  -> AiTuner       : style + correction du morceau + priorité + goûts retenus
```

- **Ce que fait l'IA, ce qu'elle ne fait pas.** Le réseau reconnaît le contenu. Les réglages associés à chaque famille sont choisis à la main (`AiTuner.TARGETS`) : c'est là qu'on ajuste le rendu. Le volume, l'équilibre et le limiteur ne sont jamais modifiés, et l'IA ne dépasse pas +15 dB de basses.
- **Correction du morceau** : l'équilibre mesuré est comparé à un profil type (médiane de 9 musiques libres). Au-delà de 3 dB d'écart, l'IA corrige d'un tiers environ, 3 dB au plus par bande. Un morceau aux graves déjà forts reçoit moins de basses ; un instrument seul sans grave n'est pas « corrigé ». D'après le code d'Android, l'analyseur est placé avant les effets : l'IA mesure l'original, pas son propre réglage.
- **Goûts** : trois réglages (basses, voix, aigus) retenus pour chaque famille, sur le téléphone uniquement.
- **3D** : l'IA choisit l'ambiance (Concert pour le classique et le jazz, Jeu pour l'action), au casque seulement.
- **Sans bibliothèque native** : `assets/yamnet.bin` (3,8 Mo) est lu par `YamNet.kt`. Rien à mettre à jour pour les nouvelles architectures Android. Conversion reproductible avec `tools/export_yamnet.py`.
- **Volume faible** : si la capture est trop basse pour 8 bits, l'analyseur passe dans le mode amplifié d'Android et recommence.
- **IA automatique** : quatre écoutes d'une seconde rapprochées au début d'un morceau, puis une toutes les 12 secondes, seulement si du son joue et que le moteur est allumé. Un nouveau titre relance l'analyse aussitôt si l'accès au titre est autorisé ; sinon, deux écoutes différentes de suite suffisent. Toute modification manuelle du son la désactive.
- **Arrière-plan** : Android vérifie l'autorisation à l'ouverture de l'analyseur. Il faut donc l'activer avec BoostZ à l'écran ; il est ensuite gardé ouvert. Ce comportement est à confirmer sur téléphone, car il peut varier selon le fabricant.
- **Doute** : si aucun genre ne ressort, l'IA répond « Musique » et applique un réglage doux.

Pour aller plus loin : remplacer `AiTuner.TARGETS` par un petit modèle entraîné sur les préférences d'auditeurs (il faut collecter ces données avec leur accord).

## 7. Monétisation

Le projet a deux éditions, compilées à partir du même code :

| | Libre (par défaut) | Commerciale |
|---|---|---|
| Modules | Tous ouverts | Certains réservés au Premium |
| Bibliothèques AdMob, UMP, Play Billing | Absentes de l'APK | Présentes |
| Accès à Internet | Non déclaré | Oui |
| Commande | `assembleLibreRelease` | `assembleCommercialeRelease` |

Le code commun n'appelle que `Edition` et les fonctions `Edition…` de `EditionUi.kt`. Chaque édition fournit sa version de ces deux fichiers : une modification de l'une doit garder les mêmes noms dans l'autre. Le workflow Compatibilité compile et teste les deux, pour que le code mis de côté reste utilisable.

La suite de cette partie concerne l'édition commerciale.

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
2. Politique de confidentialité en ligne (obligatoire : autorisation micro).
3. Play Console : déclarer la sécurité des données et le service de premier plan `specialUse`.
4. Édition commerciale seulement : déclarer les publicités et remplacer les identifiants AdMob de test.
5. Faire relire les traductions par des locuteurs natifs.
