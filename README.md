<img width="1080" height="2097" alt="104241" src="https://github.com/user-attachments/assets/d1fa0d93-2c3b-47a1-a1bc-79d5bbb1c362" />
<img width="1080" height="2038" alt="104239" src="https://github.com/user-attachments/assets/ffd5a540-fe32-45a3-a1e8-6e5efd6989c0" />
# BoostZ 2.5

Booster de volume et de basses, égaliseur et studio audio pour Android (Kotlin + Jetpack Compose), thème noir, vert fluorescent et turquoise.

## Fonctions (tout est ouvert, sans achat, sans publicité, sans accès à Internet)

- **Accueil** : deux gros boutons, Volume et Bass Booster, de 0 à +30 dB chacun. Aucun défilement.
- **Avertissement** automatique quand l'amplification ou l'écoute devient trop forte, dans l'application ou en notification.
- **BoostZ AI Sound** : réseau de neurones embarqué, 16 familles de sons, correction propre à chaque morceau, goûts retenus par style.
- **Son 3D** : 4 ambiances et rotation 8D, plus l'effet d'Android quand il existe.
- Égaliseur 10 bandes, préréglages, tonalité, équilibre, réverbération, limiteur (désactivé par défaut), Avant / Après.
- Smart Sound, Bass Engine Pro, contrôle dynamique et normaliseur, profils par casque et profils illimités, spectre 32 bandes, protection auditive.

**8 langues** : anglais (par défaut), français, allemand, espagnol, portugais, italien, russe, chinois.

> Téléphones : Android 6 et plus récents, toutes tailles d'écran.
>
> Android ne garantit pas qu'une application puisse traiter le son de toutes les autres. Voir `docs/DOCUMENTATION_TECHNIQUE.md`.

## Compiler l'APK (sans PC)

1. Poussez ce dossier sur votre dépôt GitHub (branche `main`).
2. L'onglet **Actions** lance les tests puis la compilation, et publie l'APK dans **Releases**.
3. Le code d'achat et de publicité est conservé à part, dans `app/src/commerciale`. Pour l'utiliser plus tard : **Actions > Build & Release APK > Run workflow**, cochez « Édition commerciale ».

## Vérifier la compatibilité (sans PC)

**Actions > Compatibilité Android 6 à 16 > Run workflow** : installe et parcourt l'application sur six Android émulés, dont deux sans services Google. Le résumé indique réussite ou plantage, et les captures d'écran sont à télécharger en bas de la page.

## Documentation

- `docs/DOCUMENTATION_TECHNIQUE.md` : architecture, moteur audio, limites d'Android, monétisation, IA.
- `docs/RAPPORT_MODIFICATIONS.md` : ce qui a changé.
- `docs/LICENCES_TIERCES.md` : modèle d'IA et extraits de test.
- `docs/RAPPORT_TESTS.md` : ce qui a été testé, et la liste à vérifier sur téléphone.
