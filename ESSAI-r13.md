# Séance 1 : essai de la version r13 (6e et 7e tours), environ 1 h 30
Rien n'est en ligne avant que cette liste soit verte. Ne fermer aucun programme d'Erwann. Lancer avant tout : `adb shell setprop log.tag.SixHours DEBUG`.
Entre deux jardins : `adb shell am force-stop com.erwannl.sixhours`, puis `adb shell am start -n com.erwannl.sixhours/.LaunchActivity --ei level N [--ez inside true]`.

## A. Bloquants (si l'un échoue, pas de mise en ligne)
1. Jardin 1, grandeur réelle, attendre 3 s, regarder en bas : une ombre, AUCUN corps ni chapeau gris. Sinon retirer `shadow.load()` dans InsideGarden.kt.
2. Jardin 1 non résolu, place du bac : le soleil disparaît vers 7 h 15, comme sur l'étiquette. Les planches ne cachent ni la page ni les textes. « Stand up » : la maison reprend sa hauteur.
3. Résoudre le jardin 1, nouveau bouton vert « See it as the tomatoes do » : non coupé, jardin d'abord, bac après 2,5 s, « Table » ramène.
4. Jardin 3 : à 10 h la remise refuse et la page dit pourquoi ; à 13 h 30 elle bouge. Idem avec inside (le geste tire le soleil à 10 h).
5. Jardin 7 : « ? » partout ; tomates à 2,5 m est / 4,25 m sud, menthe à 4,5 m ouest / 3,5 m nord puis tournée ; Play ; au coucher, chiffres et 3 étoiles. Reset, bouger un bac pendant Play : phrase rouge. Idem inside.
6. Visite complète, dernière scène, démarrage à froid, douze jardins ouverts : aucun plantage.

## B. Mesures
7. Jardin 12 inside, immobile 1 min : images/s avant et après « the headset is spared, step 1 ». Une ombre saute-t-elle à l'oeil ?
8. Temps de première entrée (r11 : 8 à 10 s) et lignes « a long frame ... after ».

## C. À regarder
9. Ombre du joueur du lever au coucher, près d'un bac et d'un mur, Tromsø à minuit.
10. Table : taper en tremblant un peu ; taper un mur bas (secousse et son) ; lettre ouverte, pincer dans le vide : elle reste.
11. Marcher 2 m puis glisser un bac : il reste sous la main.
12. Jardin 2 résolu, place des tomates : pas de soleil au-dessus du toit de 10 h 05 à 13 h.

## D. Prises pour la vidéo, après A
Ombre du joueur ; bac où le soleil passe vraiment derrière le toit ; un essai raté puis la solution ; jardin 7 au coucher ; chaise, même cadre au soleil puis à l'ombre ; Melbourne avec le soleil qui bouge.

## E. Ajout du 29 décembre
13. Installation neuve (`adb shell pm clear com.erwannl.sixhours`), jardin 1, laisser la main montrer, puis ne rien faire 7 s : la note dit « Too far to reach? », deux lignes non coupées. Prendre le soleil : elle ne revient plus.
