# 🗑️ Rappel Poubelles

Petite appli Android qui rappelle de sortir les poubelles, la veille du passage du camion.

- Poubelle **jaune** et poubelle **noire** : jour de passage + toutes les semaines / semaines paires / semaines impaires.
- Le rappel sonne comme un réveil, à l'heure choisie (19:00 par défaut).
- Il **resonne toutes les 15, 30, 45 min ou 1 h** tant qu'on n'a pas **glissé le bouton vers la droite**.
- Le **bouton OFF** du téléphone coupe la sonnerie en cours, mais elle **revient à la prochaine relance**. Seul le glissement vers la droite arrête tout.
- L'écran **clignote en jaune** pour la poubelle jaune, **en violet** pour la noire (et les deux en alternance si les deux passent le même jour).
- Mode **« une semaine sur deux, à partir d'une date »** : insensible aux années à 53 semaines.
- **Jours fériés automatiques** : les collectes de la semaine sont décalées d'un jour à partir du férié (Pâques, Ascension et Pentecôte calculés chaque année).
- **Calendrier PDF de la mairie** consultable depuis l'appli.
- **Import / export des réglages** (fichier texte).
- **Collectes décalées** (jours fériés) : report à un autre jour ou annulation.
- **Choix de la sonnerie** parmi les alarmes, sonneries et notifications du téléphone.
- Heure limite (« Ne plus resonner après », 23:00 par défaut) pour ne pas être réveillé la nuit.
- Les rappels reviennent tout seuls après un redémarrage du téléphone.

## Fabriquer l'APK

GitHub fabrique l'APK tout seul à chaque modification envoyée sur `main` (onglet **Actions**).
La dernière version à télécharger est dans **Releases** (colonne de droite de la page du dépôt) : fichier `RappelPoubelles.apk`.

La clé de signature est rangée dans les secrets du dépôt (**Settings → Secrets and variables → Actions** : `RP_KEYSTORE_B64` et `RP_STORE_PASSWORD`), jamais en fichier.

## Installer sur le téléphone

1. Copie `RappelPoubelles.apk` sur le téléphone et ouvre-le (autorise « sources inconnues » si on te le demande).
2. Ouvre **Rappel Poubelles** :
   - règle la poubelle jaune et la poubelle noire, puis active-les ;
   - règle l'heure du rappel, la relance et l'heure limite ;
   - en bas, appuie sur chaque bouton de la partie **« À régler une seule fois »** jusqu'à voir « ✅ Toutes les autorisations sont en place » ;
   - appuie sur **Tester la sonnerie maintenant**.

## Bon à savoir

- Les semaines suivent la numérotation officielle (ISO), comme les calendriers de collecte des mairies. L'appli affiche en haut la semaine en cours et sa parité, pour comparer avec ton calendrier.
- **Attention fin décembre 2026** : 2026 compte 53 semaines. La semaine 53 (28/12 au 03/01) et la semaine 1 de 2027 sont donc toutes les deux impaires. Vérifie le calendrier de ta commune pour cette période.
- La clé de signature n'est **pas** dans le projet. Elle est dans les secrets du dépôt GitHub, et l'original (`rappelpoubelles.jks` + `SECRETS-Rappel-Poubelles.txt`) est à garder hors ligne, sur une clé USB. Sans elle, les mises à jour ne pourraient plus s'installer par-dessus l'ancienne version.
