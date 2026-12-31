# Rapport des tests

## Limite importante
L'environnement de travail n'avait accès ni au SDK Android ni aux dépôts Google et Maven. **Aucun APK n'a été compilé et rien n'a été testé sur un téléphone.** La première vraie compilation est celle de GitHub Actions.

## Réellement vérifié
| Contrôle | Résultat |
|---|---|
| 71 tests unitaires pour l'édition libre, 75 pour la commerciale (calculs audio, son 3D, IA, spectre, protection auditive et avertissements, sauvegarde, compatibilité avec les données 1.0, import de profils, traductions, signature d'achat) | Réussis |
| Compilation Kotlin 2.0.21 de tout le code avec des substituts des API Android, Compose, AdMob et Billing | Aucune erreur |
| Appels Compose placés dans un contexte autorisé | Aucune erreur |
| Manifeste, ressources XML et workflow | Syntaxe valide |
| Simulation de la chaîne audio d'Android jusqu'à +30 dB, avec et sans limiteur, sur 5 morceaux réels | Voir la documentation |
| Tailles de l'accueil calculées pour 5 formats d'écran | Deux molettes entières, sans défilement |

Les substituts ont été écrits à la main : ils détectent les fautes de type et de nom, mais pas une différence avec les vraies bibliothèques. Le script Gradle et les règles R8 n'ont pas été exécutés.

## Compatibilité (2.2)
- Vérifié ici : le code compile sans les fonctions de notification, de service et de décodage apparues avec Android 7 et 8. Les scripts d'essai ont été testés avec un faux téléphone, y compris la détection d'un plantage.
- **Pas encore exécuté** : le workflow « Compatibilité Android 6 à 16 ». C'est lui qui dira si l'application s'ouvre vraiment sur chaque version.
- Un émulateur ne remplace pas un vrai téléphone pour juger le son, le Bluetooth ou la gestion de batterie des fabricants.

## Tests de l'IA
- Le réseau en Kotlin a été comparé à une implémentation de référence du modèle de Google sur 75 extraits : écart maximal de 0,09 sur une échelle de 0 à 1, dû aux arrondis.
- La chaîne complète a été simulée d'après le code source d'Android (captures 8 bits, retards, coupures, volume à -30 dB) sur 19 enregistrements réels :

| Contenu | Son fort | Son faible (capture amplifiée par Android) |
|---|---|---|
| 3 voix parlées | Voix, 99 à 100 % | Voix, 99 % |
| Chant solo | Chant, 99 % | Chant, 93 % |
| Dubstep | Électronique, 97 % | Électronique, 95 % |
| Techno | Électronique, 85 % | Électronique, 78 % |
| Mozart | Classique, 95 % | Classique, 79 % |
| Brahms | Classique, 89 % | « Musique », 55 % |
| Vivaldi | Classique, 81 % | Acoustique, 74 % |
| Trompette | Jazz, 96 % | Jazz, 96 % |
| Saxophone | Jazz, 94 % | « Musique », 79 % |
| Hip-hop | Hip-hop, 87 % | « Musique », 56 % |
| Guitare | Acoustique, 83 % | « Musique », 76 % |
| Flamenco | Acoustique, 56 % | « Musique », 98 % |
| Explosions | Action, 99 % | Électronique, 74 % (erreur) |
| Piano, folk, jazz moderne, basse-batterie | « Musique » : genre non précisé | « Musique » |

- L'IA est donc nettement moins précise quand le volume du lecteur est très bas. « Musique » applique un réglage doux.
- Limites : les regroupements ont été réglés avec ces mêmes extraits, donc ces chiffres sont optimistes. Aucun extrait de rock, metal, pop, R&B, reggae, musique latine ni jeu vidéo n'était disponible : ces familles n'ont jamais été essayées. Temps de calcul mesuré sur ordinateur (39 ms), pas sur téléphone.

## À vérifier sur téléphone
Commencez toujours à volume bas, surtout au casque.

- [ ] Ouverture, intro, trois onglets, rotation
- [ ] Molettes volume et basses, avec Spotify puis YouTube
- [ ] Égaliseur, préréglages, tonalité, équilibre, réverbération
- [ ] « Boost propre » activé / désactivé : écouter la différence
- [ ] Accueil : deux molettes entières, sans défilement, en portrait et en paysage
- [ ] Volume au-delà de +10 dB : fenêtre d'avertissement, bouton « Baisser », puis palier rouge à +19 dB
- [ ] Même chose pour les basses au-delà de +15 dB
- [ ] Limiteur activé : mêmes avertissements 5 dB plus haut
- [ ] BoostZ en arrière-plan, casque, volume fort : notification avec « Baisser »
- [ ] Limiteur désactivé après une première installation
- [ ] Limiteur activé, +30 dB de basses : la voix doit rester audible
- [ ] Limiteur désactivé : trouver le niveau où la saturation devient gênante, sur haut-parleur
- [ ] Avant / Après : différence audible, retour automatique après 10 s
- [ ] IA, analyse ponctuelle : un podcast, puis du rock, de la pop, un jeu
- [ ] IA automatique : l'activer, passer sur Spotify ou YouTube 2 minutes, revenir voir ce qu'elle a reconnu
- [ ] IA automatique à faible volume, puis en Bluetooth
- [ ] IA automatique : changer un réglage à la main doit la désactiver
- [ ] Batterie après 1 h avec l'IA automatique
- [ ] Modes Automatique / Global / Lecteurs dans Studio > État du moteur
- [ ] Son 3D au casque : différence entre les 4 ambiances, sans côté plus fort que l'autre
- [ ] Rotation 8D : mouvement régulier, sans à-coup ni grésillement
- [ ] IA : changer de titre et vérifier que la famille change ; régler ses goûts et les retrouver ensuite
- [ ] Spectre : demande d'autorisation, animation, refus
- [ ] Protection auditive au casque : alerte après 10 s, bouton Baisser le volume, rappel de pause
- [ ] Profils : sauvegarde, renommage, partage, import, suppression
- [ ] Casque Bluetooth : branchement, débranchement, profil automatique
- [ ] Appel entrant pendant la musique, puis reprise
- [ ] Redémarrage du téléphone
- [ ] Aucune publicité ni mention « Premium » ; dans les réglages Android, aucune donnée mobile utilisée
- [ ] Halo des molettes : fixe au repos, pulse pendant la rotation, s'arrête quand on lâche
- [ ] Version commerciale seulement : publicités de test, achat, restauration, remboursement
- [ ] Les 8 langues, texte agrandi, TalkBack
- [ ] Workflow Compatibilité au vert, puis au moins deux vrais fabricants (Samsung et Xiaomi, par exemple)
- [ ] Écran éteint 30 min avec de la musique : BoostZ doit rester actif
