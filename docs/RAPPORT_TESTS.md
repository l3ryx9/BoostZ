# Rapport des tests

## Limite importante
L'environnement de travail n'avait accès ni au SDK Android ni aux dépôts Google et Maven. **Aucun APK n'a été compilé et rien n'a été testé sur un téléphone.** La première vraie compilation est celle de GitHub Actions.

## Réellement vérifié
| Contrôle | Résultat |
|---|---|
| 53 tests unitaires (calculs audio, IA, spectre, protection auditive, sauvegarde, compatibilité avec les données 1.0, import de profils, traductions, signature d'achat) | Réussis |
| Compilation Kotlin 2.0.21 de tout le code avec des substituts des API Android, Compose, AdMob et Billing | Aucune erreur |
| Appels Compose placés dans un contexte autorisé | Aucune erreur |
| Manifeste, ressources XML et workflow | Syntaxe valide |
| Simulation du limiteur d'Android | Voir la documentation |

Les substituts ont été écrits à la main : ils détectent les fautes de type et de nom, mais pas une différence avec les vraies bibliothèques. Le script Gradle et les règles R8 n'ont pas été exécutés.

## Compatibilité (2.2)
- Vérifié ici : le code compile sans les fonctions de notification, de service et de décodage apparues avec Android 7 et 8. Les scripts d'essai ont été testés avec un faux téléphone, y compris la détection d'un plantage.
- **Pas encore exécuté** : le workflow « Compatibilité Android 6 à 16 ». C'est lui qui dira si l'application s'ouvre vraiment sur chaque version.
- Un émulateur ne remplace pas un vrai téléphone pour juger le son, le Bluetooth ou la gestion de batterie des fabricants.

## Tests de l'IA
- Le réseau en Kotlin a été comparé à une implémentation de référence du modèle de Google sur 75 extraits : écart maximal de 0,09 sur une échelle de 0 à 1, dû aux arrondis.
- La chaîne complète a été simulée d'après le code source d'Android (captures 8 bits, retards, coupures, volume à -30 dB) sur 19 enregistrements réels :

| Contenu | Famille reconnue |
|---|---|
| 3 voix parlées | Voix, 99 à 100 % |
| Chant solo | Chant, 96 à 98 % |
| Dubstep | Électronique, 89 à 95 % |
| Hip-hop | Hip-hop et R&B, 50 à 83 % |
| Mozart, trompette | Acoustique et classique, 60 à 95 % |
| Vivaldi, saxophone | Acoustique et classique le plus souvent, sinon « Musique » |
| Techno | Électronique, 46 à 55 %, hésite avec « Musique » |
| Piano, folk, jazz, basse-batterie | « Musique » : genre non précisé |
| Explosions | Jeu ou film d'action, sauf dans un cas de capture sur trois |

- Limites : les regroupements ont été réglés avec ces mêmes extraits, donc ces chiffres sont optimistes. Aucun extrait de rock, de pop ni de jeu vidéo n'était disponible. Temps de calcul mesuré sur ordinateur (39 ms), pas sur téléphone.

## À vérifier sur téléphone
Pour les modules Premium, utilisez l'APK de test (Actions > Run workflow > cocher la case).

- [ ] Ouverture, intro, trois onglets, rotation
- [ ] Molettes volume et basses, avec Spotify puis YouTube
- [ ] Égaliseur, préréglages, tonalité, équilibre, réverbération
- [ ] « Boost propre » activé / désactivé : écouter la différence
- [ ] Boost élevé : avertissement affiché, puis plage +30 dB
- [ ] Avant / Après : différence audible, retour automatique après 10 s
- [ ] IA, analyse ponctuelle : un podcast, puis du rock, de la pop, un jeu
- [ ] IA automatique : l'activer, passer sur Spotify ou YouTube 2 minutes, revenir voir ce qu'elle a reconnu
- [ ] IA automatique à faible volume, puis en Bluetooth
- [ ] IA automatique : changer un réglage à la main doit la désactiver
- [ ] Batterie après 1 h avec l'IA automatique
- [ ] Modes Automatique / Global / Lecteurs dans Studio > État du moteur
- [ ] Surround 3D au casque ; message clair si indisponible
- [ ] Spectre : demande d'autorisation, animation, refus
- [ ] Protection auditive au casque : alerte après 10 s, bouton Baisser le volume, rappel de pause
- [ ] Profils : sauvegarde, renommage, partage, import, suppression
- [ ] Casque Bluetooth : branchement, débranchement, profil automatique
- [ ] Appel entrant pendant la musique, puis reprise
- [ ] Redémarrage du téléphone
- [ ] Publicités de test : bannière, interstitiel après le 3e module, vidéo récompensée
- [ ] Achat, restauration et remboursement (piste de test interne Google Play)
- [ ] Aucune publicité en Premium
- [ ] Les 8 langues, texte agrandi, TalkBack
- [ ] Workflow Compatibilité au vert, puis au moins deux vrais fabricants (Samsung et Xiaomi, par exemple)
- [ ] Écran éteint 30 min avec de la musique : BoostZ doit rester actif
