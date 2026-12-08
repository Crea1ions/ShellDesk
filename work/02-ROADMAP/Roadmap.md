Roadmap --- ShellDesk
Document de référence pour l'évolution fonctionnelle et technique de
ShellDesk. Dernière mise à jour : 8 décembre 2026.

Règle de pilotage : un seul chantier actif à la fois. Chaque
chantier doit être implémenté, testé sur téléphone et tablette, relu,
puis commité et poussé avant d'ouvrir le suivant.

1. État général
ShellDesk est une application Android qui fournit une expérience de
bureau inspirée de Linux. Elle combine une interface desktop Compose, un
gestionnaire de fenêtres, des applications intégrées, un système de
fichiers virtuel et un terminal reposant principalement sur les outils
Android et des implémentations JVM.
Socle validé
- Identifiant Android : com.shelldesk.desktop.
- Branche de référence : main.
- Build : ./gradlew assembleDebug.
- Tests complets : JDK 21, puis ./gradlew :app:testDebugUnitTest.
- Tests unitaires et Robolectric validés : 21 tests au dernier état
  connu.
- Installation et validation manuelle effectuées sur téléphone et
  tablette.
- Protection des modifications non enregistrées de l'éditeur de texte
  validée sur les deux formats d'appareil.
État Git connu
Dernier commit connu : 1803e31 feat: improve user account creation,
poussé sur origin/main. Le dépôt était propre à cette date. Vérifier
git status et git log avant toute nouvelle intervention.
2. Principes de conduite
1. Un chantier à la fois. Ne pas démarrer un chantier dépendant
   tant que le précédent n'est pas validé et commité.
2. Pas de régression mobile. Vérifier les interfaces en COMPACT,
   MEDIUM et EXPANDED, sur téléphone et tablette lorsque le changement
   touche l'interface.
3. Pas de migration destructive. Ne pas introduire de changement
   Room susceptible de déclencher fallbackToDestructiveMigration sans
   décision explicite et plan de migration.
4. Préserver les données utilisateur. Toute opération de fermeture,
   ouverture ou changement de profil doit préserver les modifications
   non enregistrées.
5. Architecture honnête. Ne pas présenter comme fonctionnel un
   backend ou une commande qui n'est qu'émulé, simulé ou installé sans
   pouvoir s'exécuter.
6. Tests reproductibles. Ajouter des tests ciblés pour les
   transitions d'état et les régressions ; exécuter la suite complète
   avant livraison.
7. Livraison explicite. Pour chaque chantier : rapport des
   changements, tests, limites connues, validation appareil, commit et
   push.
8. Pas de renommage risqué du système de fichiers virtuel
   (mint_root, chemins historiques, préfixes) dans les chantiers
   d'interface ou de terminal sans plan de migration distinct.
3. Décisions produit et architecture déjà prises
  Sujet                               Décision
  applicationId                     com.shelldesk.desktop

  namespace                         Conserver com.example pour le
moment

  Identité                            Séparer username technique et
fullName affiché

  Identifiant système                 username défini à la création
initiale, puis non modifiable

  Nom affiché                         fullName modifiable
ultérieurement

  Installation existante              Conserver l'identifiant historique
mint

  Fichiers texte                      Ouvrir par défaut dans l'éditeur de
texte

  Code source                         Ouvrir dans Code Studio uniquement
via une action explicite / menu
contextuel

  Éditeur de texte                    Le retirer des lanceurs et du menu,
mais conserver son enum et son
ouverture programmatique

  Images                              Remplacer l'éditeur d'image par une
visionneuse minimale en lecture
seule

  Modifications non enregistrées      Demander Enregistrer / Ne pas
enregistrer / Annuler à la
fermeture et lors des opérations
concernées

  Terminal                            Ne pas assimiler l'installation
d'un paquet à la capacité de lancer
son binaire
Chantiers                           Un seul chantier actif à la fois
4. Roadmap détaillée
Les statuts ci-dessous reflètent le dernier état connu. Ils doivent être
vérifiés dans le dépôt avant de lancer un chantier.
C-ID --- Identifiant Android
Statut : TERMINÉ / VALIDÉ
- [x] Remplacer l'applicationId par com.shelldesk.desktop.
- [x] Vérifier l'installation sur téléphone et tablette.
- [x] Vérifier que l'ancien identifiant de package n'est plus utilisé.
- [x] Accepter la désinstallation/réinstallation pendant la phase de
  développement.
- [x] Conserver namespace = com.example sans changement associé.
C0 --- Sécurité des ouvertures dans l'éditeur de texte
Statut : TERMINÉ / VALIDÉ
- [x] Empêcher l'ouverture d'un second fichier d'écraser le contenu
  non enregistré d'une fenêtre déjà ouverte.
- [x] Ouvrir une fenêtre dédiée lorsque l'action demande une nouvelle
  ouverture.
- [x] Ajouter un test de non-régression Robolectric.
- [x] Mettre à jour la documentation de build et de tests.
- [x] Valider sur téléphone et tablette.
C0.1 --- Protection des modifications non enregistrées
Statut : TERMINÉ / VALIDÉ
- [x] À la fermeture d'une fenêtre d'éditeur modifiée, proposer
  Enregistrer / Ne pas enregistrer / Annuler.
- [x] Couvrir le bouton de fermeture, Ctrl+W et les chemins de
  fermeture applicables.
- [x] Empêcher la fermeture si l'enregistrement échoue.
- [x] À la sortie de l'application, détecter aussi les fenêtres
  d'éditeur minimisées.
- [x] Lors d'un changement d'utilisateur, traiter les éditeurs
  modifiés un par un.
- [x] Annuler entièrement le changement d'utilisateur si l'utilisateur
  choisit Annuler.
- [x] Ajouter les tests unitaires/Robolectric.
- [x] Valider sur téléphone et tablette.
Limites connues : - Un arrêt forcé du processus Android ou un
balayage de l'application hors des applications récentes ne garantit pas
l'affichage du dialogue. - Code Studio possède son propre état d'édition
; sa protection à la fermeture reste un chantier distinct. -
L'authentification lors du changement de profil depuis l'écran de
verrouillage reste un sujet de sécurité séparé.
C0.2 --- Améliorations de création de compte
Statut : TERMINÉ / VALIDÉ
- [x] Ajouter la confirmation du mot de passe.
- [x] Ajouter l'affichage/masquage des champs de mot de passe.
- [x] Afficher une erreur de correspondance lorsque la confirmation
  est renseignée.
- [x] Désactiver la création si le nom d'utilisateur est vide ou si
  les mots de passe diffèrent.
- [x] Créer les nouveaux comptes avec le rôle Standard.
- [x] Masquer le sélecteur administrateur et le rôle dans la liste
  utilisateur.
- [x] Ne pas modifier le schéma Room.
- [x] Valider sur téléphone et tablette.
C1 --- Identité ShellDesk et identité utilisateur
Statut : TERMINÉ / VALIDÉ
- [x] Distinguer username technique et fullName affiché.
- [x] Définir le username lors de la première création de profil.
- [x] Rendre le username non modifiable après création.
- [x] Permettre la modification de fullName.
- [x] Conserver mint pour les installations existantes.
- [x] Gérer le cas où l'assistant de première configuration est
  ignoré.
- [x] Harmoniser les éléments visibles dépendant de l'identité, dont
  le prompt du terminal.
- [x] Éviter toute migration destructive de base de données.
- [x] Valider sur les appareils.
C2 --- Résolution centralisée de l'ouverture des fichiers
Statut : À FAIRE

Objectif : disposer d'une seule règle cohérente pour déterminer
quelle application ouvre un fichier, quel que soit le point d'entrée.

Travaux : - \(\) Cartographier tous les points d'ouverture :
double-clic, menu contextuel, gestionnaire de fichiers, bureau, terminal
et actions internes. - \(\) Définir un résolveur central
chemin/type MIME/extension → application cible. - \(\) Appliquer les
décisions produit : fichiers texte vers Text Editor ; code source vers
Text Editor par défaut, Code Studio uniquement sur demande explicite ;
images vers la future visionneuse. - \(\) Prévoir un comportement de
repli explicite pour les formats inconnus. - \(\) Éviter les règles
d'association dupliquées entre FileManagerApp, DesktopShell,
ShellEngine et ViewModel. - \(\) Préserver l'état des fenêtres et les
modifications non enregistrées. - \(\) Ajouter des tests pour
extensions connues, inconnues, casse, chemins sans extension et
ouvertures répétées. - \(\) Vérifier les menus contextuels et
l'ouverture depuis chaque point d'entrée.

Critères d'acceptation : - Une même action produit le même résultat quel
que soit son point d'entrée. - Le code source n'est pas automatiquement
détourné vers Code Studio. - Les fichiers image sont dirigés vers la
visionneuse lorsqu'elle sera disponible. - Aucun contenu non enregistré
n'est écrasé.
C3 --- Retirer Text Editor des lanceurs sans supprimer l'application
Statut : À FAIRE --- dépend de C2

Objectif : retirer l'éditeur de texte de la navigation visible tout
en conservant son usage contextuel et programmatique.

Travaux : - \(\) Ajouter une propriété de visibilité/éligibilité au
lancement dans le modèle des applications, ou un mécanisme équivalent
centralisé. - \(\) Exclure EDITOR du menu des applications. - \(\)
Exclure EDITOR du sélecteur et des raccourcis du panneau latéral. - \(\) Gérer les profils existants qui auraient déjà EDITOR épinglé. - \(\) Conserver l'enum MintAppId.EDITOR, le routage, les fenêtres
existantes et l'ouverture depuis les associations de fichiers. - \(\)
Ne pas masquer Code Studio. - \(\) Vérifier qu'une fenêtre Text Editor
déjà ouverte reste accessible dans les onglets et peut être fermée
normalement.

Critères d'acceptation : - Text Editor n'apparaît plus comme application
lançable depuis le menu ou le panneau latéral. - Les fichiers texte
continuent à s'ouvrir dans Text Editor via le résolveur. - Code Studio
reste visible et lançable.
C4 --- Code Studio : état initial vide et réouverture fiable
Statut : À FAIRE --- indépendant après C2/C3 selon le routage

Objectif : ouvrir Code Studio sans fichier imposé et fiabiliser le
cycle de vie des onglets.

Travaux : - \(\) Supprimer l'ouverture automatique du premier fichier
du workspace au démarrage. - \(\) Afficher un état vide avec des
actions Ouvrir et Créer. - \(\) Corriger la réouverture d'un chemin
déjà utilisé après fermeture (notamment les effets Compose dont la clé
ne change pas). - \(\) Vérifier la gestion de plusieurs
fenêtres/instances selon la décision produit. - \(\) Évaluer la
persistance des onglets et du contenu non enregistré. - \(\) Ajouter
des garde-fous sur les fichiers binaires et volumineux. - \(\) Évaluer
le coût du calcul des numéros de ligne à chaque frappe. - \(\)
Documenter précisément les capacités réelles : pas de prétention à une
coloration syntaxique ou à un runtime Python si ces fonctions ne sont
pas présentes.

Critères d'acceptation : - Code Studio démarre sans ouvrir
automatiquement un fichier. - Ouvrir, fermer puis rouvrir le même
fichier fonctionne. - Les fichiers volumineux/binaires sont traités sans
bloquer ou corrompre l'interface. - Les fonctions affichées
correspondent aux capacités réellement implémentées.
C5 --- Remplacer Image Editor par une visionneuse en lecture seule
Statut : À FAIRE --- après C2 recommandé

Objectif : supprimer les fonctions d'édition d'image actuelles et
proposer une visionneuse simple et fiable.

Travaux : - \(\) Définir les formats pris en charge (PNG, JPEG, WEBP,
BMP selon les capacités de décodage retenues). - \(\) Concevoir une
visionneuse en lecture seule. - \(\) Ajouter ajustement à la fenêtre et
zoom/panoramique si cela reste simple et performant. - \(\) Prévoir
rotation uniquement si le besoin est confirmé. - \(\) Retirer Image
Editor des lanceurs, du routage et des associations. - \(\) Nettoyer
les références spécifiques à l'ancien éditeur (catalogue, commandes
simulées, documentation, tests). - \(\) Conserver les éléments
graphiques génériques ou références GIMP qui ne sont pas propres à
l'ancien éditeur. - \(\) Définir le comportement en cas de format non
pris en charge ou d'image trop volumineuse.

Critères d'acceptation : - Un double-clic sur une image ouvre la
visionneuse. - Aucune action d'édition ou de sauvegarde d'image n'est
proposée. - Le décodage d'une image volumineuse ne provoque pas de
blocage ou d'épuisement mémoire.
C6 --- Code Studio : coloration syntaxique et état persistant
Statut : À FAIRE --- après C4

Travaux : - \(\) Choisir une solution de coloration syntaxique
compatible Android/Compose et maintenable. - \(\) Définir les langages
prioritaires. - \(\) Implémenter une coloration sans dégrader la
saisie. - \(\) Persister les onglets et les modifications non
enregistrées selon une stratégie sûre. - \(\) Ajouter une protection
contre la perte de contenu à la fermeture et au changement de fenêtre. -
\(\) Évaluer annulation/rétablissement, indentation automatique et
recherche/remplacement. - \(\) Ajouter des tests et mesurer les
performances sur un appareil modeste.

Critères d'acceptation : - La coloration reste fluide sur téléphone et
tablette. - Les états non enregistrés sont restaurés ou explicitement
signalés. - Les limites de prise en charge sont documentées.
C7 --- Stratégie d'exécution des commandes Linux
Statut : À FAIRE --- chantier de conception avant implémentation

Contexte technique confirmé : - Le terminal lance actuellement
/system/bin/sh avec des flux de sortie ligne par ligne, sans PTY. -
Les commandes intégrées JVM sont exécutées dans le processus de
l'application et ne rencontrent pas la restriction d'exécution des
ELF. - APT télécharge un index Debian Bookworm ARM64 et extrait des
paquets dans mint_root, mais l'extraction d'un paquet ne garantit pas
que son exécutable puisse être lancé. - Android/SELinux bloque
l'exécution des ELF placés dans le répertoire de données privé
inscriptible de l'application (app_data_file, restriction W^X). -
Même si l'exécution des ELF est résolue, les programmes interactifs
comme htop, vim, nano ou less nécessitent un PTY et un émulateur
de terminal gérant ANSI/cursor. - L'architecture Termux n'est pas
réutilisable en copiant simplement son bootstrap : préfixe de paquets
lié à son application, modèle de livraison natif particulier et
contraintes de cible Android différentes.

Phase C7-A --- Décision d'architecture (obligatoire avant
développement) - \(\) Produire une note comparant les options
suivantes : 1. Continuer et étendre les runners Kotlin/JVM. 2. Embarquer
des binaires natifs dans l'APK via jniLibs / emplacement d'exécution
autorisé, par ABI. 3. Construire un écosystème de paquets natifs propre
à ShellDesk, avec préfixe et chaîne de compilation adaptés. 4. Proposer
un terminal distant via SSH comme voie d'exécution des outils Linux
complets. - \(\) Évaluer pour chaque option : compatibilité
Android/targetSdk 36, ABI, taille APK, maintenance, licences, sécurité,
expérience hors ligne, installation/mise à jour des paquets et
compatibilité Play Store. - \(\) Distinguer explicitement les binaires
embarqués dans l'APK des binaires téléchargés/extraits dans le stockage
privé. - \(\) Décider si BusyBox/Toybox ou un ensemble réduit d'outils
est pertinent ; vérifier les obligations de licence avant toute
intégration. - \(\) Décider du besoin et de la portée d'un PTY et d'un
émulateur ANSI. - \(\) Faire un prototype minimal isolé avant toute
refonte du terminal. - \(\) Documenter la décision et ses compromis
dans work/03-ARCHITECTURE/Backend.md et
work/03-ARCHITECTURE/Architecture.md.

Phase C7-B --- Cohérence APT et résolution des commandes - \(\)
Distinguer les états installable, installed, runnable,
unsupported et, si nécessaire, requires-pty. - \(\) Relier les
commandes aux paquets connus au moyen des métadonnées du catalogue
plutôt que supposer qu'un nom de commande correspond toujours au nom du
paquet. - \(\) Lorsqu'une commande manque, fournir un message utile
indiquant si un paquet correspondant est disponible. - \(\) Après
installation d'un paquet non exécutable, expliquer clairement la
restriction d'exécution ; ne pas présenter cela comme un échec
d'installation. - \(\) Ne pas annoncer qu'un paquet est utilisable tant
que son exécution n'a pas été vérifiée. - \(\) Ajouter des tests sur
les états de paquet et les messages d'erreur.

Phase C7-C --- Implémentation selon décision - \(\) Implémenter
uniquement la voie retenue dans C7-A. - \(\) Conserver les commandes
JVM existantes comme solution de repli lorsqu'elles sont pertinentes. -
\(\) Ajouter une couverture ABI adaptée aux appareils réellement
ciblés. - \(\) Si PTY/ANSI est retenu, le traiter comme un sous-projet
avec tests dédiés. - \(\) Vérifier les commandes non interactives puis
les programmes interactifs séparément. - \(\) Tester sur téléphone et
tablette, et sur les versions Android ciblées. - \(\) Documenter les
commandes réellement prises en charge.

Critères d'acceptation : - Le terminal ne confond plus paquet installé
et commande exécutable. - Les messages d'erreur expliquent la cause et
la solution possible. - Les commandes annoncées comme prises en charge
fonctionnent sur les appareils ciblés. - Les programmes interactifs ne
sont déclarés supportés que si PTY et rendu terminal sont réellement
opérationnels.
C8 --- Migrations Room et versionnement du système de fichiers
Statut : À FAIRE --- chantier de fiabilité dédié

Travaux : - \(\) Inventorier le schéma Room, les données persistantes
et les chemins virtuels. - \(\) Définir une politique d'export et de
conservation des schémas. - \(\) Remplacer progressivement
fallbackToDestructiveMigration par des migrations explicites. - \(\)
Prévoir une stratégie de sauvegarde/restauration avant les migrations
sensibles. - \(\) Définir un versionnement du système de fichiers
virtuel si des transformations de chemins sont nécessaires. - \(\)
Rendre les migrations idempotentes et testables. - \(\) Tester la mise
à niveau depuis les versions réellement distribuées. - \(\) Ne pas
renommer mint_root ou /home/mint dans ce chantier sans migration
dédiée et réversible.

Critères d'acceptation : - Une mise à jour ne supprime pas
silencieusement les profils, hôtes SSH/VNC, historiques ou catalogues. -
Les migrations sont testées depuis une base issue d'une version
antérieure. - Les opérations de migration disposent d'une stratégie de
récupération documentée.
C9 --- Sécurité des données et des comptes
Statut : À FAIRE --- chantier de sécurité dédié, hors des chantiers
fonctionnels

Points relevés lors de l'audit : - \(\) Examiner le stockage des mots
de passe et secrets en base. - \(\) Évaluer le chiffrement au repos et
l'utilisation des mécanismes Android adaptés. - \(\) Examiner
allowBackup et les règles d'extraction/transfert des données. - \(\)
Vérifier les contrôles d'accès aux profils et aux opérations
sensibles. - \(\) Corriger le changement de profil depuis l'écran de
verrouillage s'il permet de contourner l'authentification attendue. - \(\) Examiner les secrets SSH/VNC et autres identifiants stockés. - \(\)
Définir des tests de sécurité et une stratégie de migration des secrets
existants.

Critères d'acceptation : - Les secrets ne sont pas conservés en clair
sans justification et mesure compensatoire. - Les sauvegardes Android ne
divulguent pas les secrets. - Les changements de profil respectent le
modèle d'authentification défini.
5. Ordre recommandé
Ordre Chantier                      Dépendance                      Priorité

    1 C-ID                          ---                             Terminé
    2 C0                            C-ID                            Terminé
    3 C0.1 / C0.2                   C0                              Terminé
    4 C1                            C0                              Terminé
    5 C2                            ---                             Haute
    6 C3                            C2                              Haute
    7 C4                            --- (coordination avec C2/C3)   Haute
    8 C5                            C2                              Moyenne
    9 C6                            C4                              Moyenne
   10 C7-A : décision terminal      ---                             Haute, conception
   11 C7-B/C : exécution terminal   C7-A                            À définir
   12 C8                            ---                             Haute, fiabilité
   13 C9                            ---                             Haute, sécurité
L'ordre entre C4, C5 et C7-A peut être ajusté au moment de la
planification, mais un seul chantier doit être actif. C8 et C9 ne
doivent pas être repoussés indéfiniment : ils sont des sujets de
fiabilité et de sécurité, même s'ils ne sont pas des évolutions
visibles.
6. Définition de « terminé »
Un chantier est terminé uniquement lorsque : - \(\) Le périmètre et les
critères d'acceptation sont satisfaits. - \(\) Les tests automatisés
pertinents passent. - \(\) ./gradlew assembleDebug réussit. - \(\)
Les tests manuels pertinents sont effectués sur téléphone et tablette. -
\(\) Les limites et risques résiduels sont consignés. - \(\) La
documentation concernée est mise à jour. - \(\) Le changement est relu,
commité et poussé sur origin/main. - \(\) Le suivi
work/05-SESSIONS/TODOs.md est actualisé.
7. Hors périmètre immédiat
Ne pas entreprendre sans décision explicite : - Réécriture complète du
terminal. - Import direct du bootstrap ou du gestionnaire de paquets
Termux. - Renommage global de mint_root, /home/mint, des préfixes ou
des identifiants historiques. - Suppression du Text Editor en tant que
composant interne. - Réintroduction d'un éditeur d'image complet. -
Migration destructive de la base Room. - Multiplication de chantiers
parallèles.