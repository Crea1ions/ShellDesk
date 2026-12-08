
Suivi des tâches --- ShellDesk

    Tableau de pilotage opérationnel. La roadmap
    work/02-ROADMAP/Roadmap.md décrit le périmètre et les critères
    d'acceptation ; ce fichier suit l'avancement concret.

    Règle : un seul chantier actif à la fois. Mettre à jour ce fichier
    à chaque début, blocage, validation et commit.

1. État courant

    Chantier actif : aucun.
    Prochain chantier recommandé : C2 --- Résolution centralisée de
    l'ouverture des fichiers.
    Branche : main.
    Dernier HEAD connu :
    1803e31 feat: improve user account creation.
    État du dépôt au dernier contrôle : propre, changements poussés
    sur origin/main.
    À vérifier avant reprise : git status, git log -5 --oneline,
    branche courante et synchronisation avec origin/main.

2. Historique terminé
C-ID --- Identifiant Android

    applicationId remplacé par com.shelldesk.desktop.
    Installation vérifiée sur téléphone.
    Installation vérifiée sur tablette.
    Ancien identifiant vérifié comme absent.
    Commit/push effectués.

C0 --- Protection contre l'écrasement d'un éditeur ouvert

    Ouverture d'un second fichier sans écraser les modifications non
    enregistrées du premier.
    Test Robolectric ajouté.
    Documentation JDK/tests mise à jour.
    Tests automatisés validés.
    Validation téléphone et tablette.
    Commit e371997 fix: preserve unsaved text editor changes.
    Commit c9ab5c9 docs: document Java 21 test requirement.
    Push sur origin/main.

C0.1 --- Avertissement de modifications non enregistrées

    Dialogue Enregistrer / Ne pas enregistrer / Annuler.
    Fermeture par X.
    Fermeture par Ctrl+W.
    Sortie de l'application, y compris éditeurs minimisés.
    Changement d'utilisateur avec traitement séquentiel des éditeurs
    modifiés.
    Annulation globale du changement d'utilisateur.
    Échec d'enregistrement : fenêtre conservée ouverte.
    Tests Robolectric ajoutés et suite complète validée.
    Tests manuels téléphone et tablette.
    Commit 07f442d fix: protect unsaved text editor changes.
    Push sur origin/main.

C0.2 --- Création de compte

    Confirmation du mot de passe.
    Affichage/masquage des champs.
    Validation de correspondance.
    Création désactivée si les champs ne sont pas valides.
    Nouveaux comptes créés en rôle Standard.
    Sélecteur administrateur retiré de l'interface.
    Aucun changement de schéma Room.
    Tests téléphone et tablette.
    Commit 1803e31 feat: improve user account creation.
    Push sur origin/main.

C1 --- Identité ShellDesk

    Séparation username / fullName.
    username défini à la création du profil.
    username non modifiable après création.
    fullName modifiable.
    Conservation de mint pour les installations existantes.
    Gestion du parcours où l'assistant initial est ignoré.
    Identité visible du terminal harmonisée.
    Aucun changement Room destructif.
    Validation sur les appareils.
    Statut confirmé terminé.

3. Prochain chantier --- C2 : résolution centralisée des fichiers

Statut : À FAIRE --- ne pas démarrer avant vérification du dépôt et
accord sur le périmètre.

    Relire les règles actuelles dans FileManagerApp,
    DesktopShell, ShellEngine et DesktopViewModel.
    Identifier tous les points d'entrée d'ouverture de fichier.
    Documenter les associations actuelles et les divergences.
    Définir le contrat du résolveur central.
    Définir les règles pour texte, code, image, format inconnu.
    Préserver la décision : texte par défaut dans Text Editor ; Code
    Studio uniquement sur demande explicite.
    Prévoir le routage image vers la future visionneuse.
    Implémenter le résolveur sans modifier les autres chantiers.
    Ajouter les tests unitaires/Robolectric pertinents.
    Exécuter ./gradlew :app:testDebugUnitTest.
    Exécuter ./gradlew assembleDebug.
    Tester sur téléphone.
    Tester sur tablette.
    Faire relire le diff et vérifier l'absence de changement hors
    périmètre.
    Mettre à jour la documentation.
    Commit et push.
    Reporter le hash du commit et les résultats ci-dessous.

Résultat / commit : à renseigner.
4. Chantiers en attente
C3 --- Masquer Text Editor des lanceurs

    Exclure Text Editor du menu des applications.
    Exclure Text Editor du sélecteur du panneau latéral.
    Gérer les raccourcis déjà épinglés dans les profils existants.
    Conserver l'enum, le routage et l'ouverture programmatique.
    Vérifier que Code Studio reste visible.
    Tester téléphone/tablette, tests automatisés, build.
    Commit/push.

C4 --- Code Studio : démarrage vide et réouverture

    Supprimer l'ouverture automatique d'un fichier au démarrage.
    Créer un état vide avec actions Ouvrir/Créer.
    Corriger la réouverture du même chemin après fermeture.
    Examiner la gestion des onglets et fenêtres.
    Ajouter des protections pour fichiers binaires et volumineux.
    Mesurer/optimiser le calcul des numéros de ligne.
    Documenter les fonctions réellement disponibles.
    Tests automatisés, build et tests appareils.
    Commit/push.

C5 --- Visionneuse d'images en lecture seule

    Définir les formats supportés.
    Concevoir l'interface responsive.
    Implémenter affichage et ajustement à la fenêtre.
    Évaluer zoom/panoramique et rotation.
    Retirer les références propres à Image Editor.
    Ajouter les tests de décodage et d'erreurs.
    Tester les images volumineuses.
    Tests automatisés, build et tests appareils.
    Commit/push.

C6 --- Code Studio : coloration et persistance

    Choisir la solution de coloration.
    Définir les langages prioritaires.
    Implémenter et mesurer les performances.
    Définir la persistance des onglets et du contenu non enregistré.
    Protéger la fermeture et le changement de fenêtre.
    Évaluer undo/redo, indentation et recherche/remplacement.
    Tests automatisés, build et tests appareils.
    Commit/push.

C7-A --- Décision d'architecture du terminal

    Décrire précisément les limites actuelles : /system/bin/sh,
    absence de PTY, flux ligne par ligne.
    Comparer les runners JVM.
    Comparer l'intégration de binaires natifs dans l'APK (jniLibs,
    ABI, emplacement exécutable).
    Comparer la construction d'un environnement natif propre à
    ShellDesk.
    Évaluer SSH comme voie d'accès à un environnement Linux complet.
    Évaluer targetSdk 36, SELinux/W^X et les contraintes de
    distribution.
    Vérifier licences et obligations de redistribution des outils
    envisagés.
    Évaluer PTY et émulation ANSI séparément de l'exécution ELF.
    Réaliser un prototype minimal si nécessaire.
    Écrire la décision et ses compromis dans
    work/03-ARCHITECTURE/.
    Faire valider la décision avant toute implémentation C7-B/C.

C7-B --- APT et états de prise en charge

    Définir les états installable / installed / runnable /
    unsupported / requires-pty.
    Définir la résolution commande → paquet.
    Améliorer le message lorsqu'une commande n'est pas installée.
    Distinguer installation réussie et exécution bloquée par
    Android.
    Ne pas afficher comme utilisable un paquet dont l'exécution
    n'est pas supportée.
    Ajouter les tests de résolution et de messages.

C7-C --- Implémentation terminal

    À planifier uniquement après décision C7-A.
    Implémenter la stratégie retenue.
    Vérifier les ABI et versions Android ciblées.
    Tester séparément commandes non interactives et interactives.
    Ajouter PTY/ANSI uniquement si retenu et réellement nécessaire.
    Documenter les commandes supportées.
    Tests automatisés, build et tests appareils.
    Commit/push.

C8 --- Migrations Room et système de fichiers

    Inventorier les données persistantes et schémas.
    Définir la politique d'export des schémas Room.
    Concevoir les migrations non destructives.
    Prévoir sauvegarde et récupération.
    Définir le versionnement du système de fichiers virtuel si
    nécessaire.
    Tester les mises à niveau depuis les versions antérieures.
    Ne pas renommer les chemins historiques sans migration dédiée.
    Commit/push.

C9 --- Sécurité

    Auditer le stockage des mots de passe et secrets.
    Examiner le chiffrement au repos.
    Examiner allowBackup et les règles de sauvegarde.
    Auditer les secrets SSH/VNC.
    Vérifier l'authentification lors des changements de profil.
    Définir les tests et la migration des secrets existants.
    Documenter les risques et corrections.
    Commit/push.

5. Journal des sessions

Date Chantier Résumé Tests / Commit
validation

À compléter C-ID Changement Téléphone + Voir
d'applicationId tablette historique Git

À compléter C0 Préservation des Tests + e371997
modifications de appareils
l'éditeur

À compléter Documentation Exigences JDK et Build/tests c9ab5c9
C0 tests documentées documentés

À compléter C0.1 Protection contre 21 tests au 07f442d
la perte de dernier état
modifications connu +
appareils

À compléter C0.2 Amélioration Téléphone + 1803e31
création de tablette
compte
À compléter C1 Identité Téléphone + À retrouver
utilisateur et tablette dans Git
identité visible
6. Commandes de vérification

Depuis la racine du dépôt :
git status
git branch --show-current
git log -5 --oneline --decorate
git fetch origin
git status -sb

Tests (JDK 21) :
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"

./gradlew :app:testDebugUnitTest
./gradlew assembleDebug

Installation sur un appareil connecté :
adb devices
adb install -r app/build/outputs/apk/debug/app-debug.apk

N'installer que si adb devices indique device pour l'appareil
concerné. -r conserve les données de l'application.
7. Modèle de clôture d'un chantier

À compléter à la fin de chaque chantier :

    Chantier :
    Périmètre livré :
    Fichiers principaux modifiés :
    Tests automatisés :
    Build :
    Validation téléphone :
    Validation tablette :
    Limites / risques restants :
    Documentation mise à jour :
    Commit :
    Push :
    Décision : terminé / à reprendre / bloqué

Génération d’une réponse en cours 
