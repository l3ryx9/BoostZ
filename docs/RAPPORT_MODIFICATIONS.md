# Rapport des modifications

## 2.4.1 vers 2.5.0
- **Publicités et achats retirés** de l'application : ni bibliothèque AdMob, ni Play Billing, ni textes Premium, ni accès à Internet. Le code est conservé dans `app/src/commerciale`, avec ses tests.
- **Molettes** : le halo ne pulse plus que pendant la rotation. Au repos, plus rien ne redessine l'accueil.

## 2.3.0 vers 2.4.1
- **Limiteur désactivé par défaut** : son plus fort, mais saturé. Une installation existante garde le réglage enregistré.
- Avertissements 5 dB plus tôt quand le limiteur est désactivé.
- Le bouton « Baisser » ramène toujours sous le palier d'alerte.
- Maximum des molettes : +30 dB (la 2.4.0 montait à +50 dB, abandonné).

## 2.2.0 vers 2.3.0
- **Tout est ouvert** : plus de Premium, de cadenas ni de publicité. Le code d'achat est conservé.
- **+30 dB sur les deux molettes**, sans réglage à activer. Nouvelle protection des basses et nouveau seuil de limiteur. Les réglages de basses déjà enregistrés gardent leur nombre de décibels.
- **Accueil** : deux gros boutons, sans défilement, à la taille de l'écran. « En cours de lecture » passe dans Studio, Avant / Après dans Égaliseur, IA et Son 3D.
- **Avertissement « trop fort »** : fenêtre dans l'application, notification prioritaire en arrière-plan, bouton « Baisser ».
- **Son 3D** : 4 ambiances, rotation 8D, traitement par oreille même sans l'effet d'Android.
- **IA** : 16 familles au lieu de 9, correction propre à chaque morceau, analyse relancée au changement de titre, goûts retenus par style.
- 70 tests unitaires (53 auparavant).

## 2.1.0 vers 2.2.0 : compatibilité
- Android 6 et 7 pris en charge (minimum précédent : Android 8), avec icônes adaptées.
- Mise en page pour petits écrans, paysage, tablettes, pliables et texte agrandi.
- Aucun plantage prévu sans services Google : achats et publicités sont simplement absents.
- Repli automatique si le téléphone refuse les effets avancés.
- Module **Compatibilité** : effets disponibles, économie de batterie, diagnostic à partager.
- Réverbération : elle était affichée « active » en mode global alors qu'Android ne l'y applique pas. Corrigé.
- Workflow **Compatibilité Android 6 à 16** : essais automatiques sur six Android émulés.

## 2.0.0 vers 2.1.0
- **BoostZ AI Sound** : réseau de neurones embarqué, analyse ponctuelle ou IA automatique, 6 priorités au choix. Remplace les « Conseils sonores » à règles fixes.
- **Avant / Après** sur l'écran principal.
- Limiteur transparent quand aucun boost n'est appliqué.
- 16 tests de plus, dont le vrai modèle sur de vrais extraits.

## 1.0.0 vers 2.0.0

### Problèmes corrigés
| Problème | Correction |
|---|---|
| Le boost était appliqué après le limiteur : saturation garantie | Mode « Boost propre » : gain avant le limiteur (l'ancien mode reste disponible) |
| Réverbération, équilibre, limiteur et profils existaient dans le moteur mais sans aucun bouton | Tous accessibles dans Égaliseur et Custom EQ Studio |
| Effets perdus après un changement de casque ou un redémarrage du serveur audio | Recréation automatique |
| Notification promettant un effet « sur tout le son du téléphone » | Texte exact dans toutes les langues |
| Sessions illimitées via un récepteur public | 8 sessions maximum |
| Cible Android 15, refusée par Google Play pour une nouvelle application | Android 16 (API 36) |

### Changements de comportement
- « Boost propre » activé par défaut : moins fort sur une musique déjà forte, mais sans saturation.
- Brancher un casque ayant un profil n'augmente jamais le boost de volume.

### Ajouts
- Onglet **Studio** : Smart Sound, surround 3D, Bass Engine Pro, contrôle dynamique et normaliseur, casques, spectre, Custom EQ Studio, état du moteur.
- **BoostZ Hearing Protection** (gratuit).
- Basses, aigus et mode de rattachement aux applications.
- Premium, publicités, consentement RGPD, vidéo récompensée.
- Allemand et portugais du Brésil ; 161 nouveaux textes par langue (2.1 comprise). Russe et chinois conservés.
- Accessibilité TalkBack des molettes et curseurs.
- 53 tests unitaires (2.1 comprise), lancés à chaque compilation.

### Identité visuelle
Logo, intro, icône, couleurs et molettes inchangés. Seule retouche : les onglets passent à trois, avec l'icône au-dessus du texte. Un orange et un rouge sont réservés aux avertissements auditifs.

### Outils
Gradle 8.9 vers 8.11.1, Android Gradle Plugin 8.7.3 vers 8.9.1, Kotlin 2.0.21 vers 2.1.0 (exigé par AdMob). Nouvelles autorisations : `RECORD_AUDIO` (demandée uniquement dans l'analyseur et l'IA), `INTERNET`, `ACCESS_NETWORK_STATE`.
