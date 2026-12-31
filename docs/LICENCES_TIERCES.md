# Éléments tiers

## Dans l'application
- **YAMNet** (`app/src/main/assets/yamnet.bin`), Google, licence Apache 2.0 : https://www.apache.org/licenses/LICENSE-2.0
  - Source : `lite-model_yamnet_classification_tflite_1.tflite`, dépôt https://github.com/googlecodelabs/odml-pathways
  - Modification : changement de format de fichier uniquement, poids identiques (`tools/export_yamnet.py`).
  - L'application le mentionne dans l'écran BoostZ AI Sound.

## Uniquement pour les tests (absents de l'APK)
- `voix_16k.u8` : extrait de « Ashiel Mystery », lu par Garth Comira, corpus LibriSpeech, CC BY 4.0 (https://www.openslr.org/12/). Raccourci et converti.
- `musique_16k.u8` : extrait de « Vibe Ace », Kevin MacLeod, CC BY 3.0. Raccourci et converti.
