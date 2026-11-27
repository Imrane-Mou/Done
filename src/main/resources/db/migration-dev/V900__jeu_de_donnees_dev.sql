-- =============================================================================
-- V900 : jeu de données de démonstration — chargé UNIQUEMENT en profil « dev »
-- (spring.flyway.locations inclut classpath:db/migration-dev).
--
-- Comptes : marie, paul, lucie, karim — mot de passe « motdepasse » pour tous
-- (empreinte BCrypt, coût 12). Aucun identifiant n'est écrit en dur : les
-- références passent par les clés naturelles (pseudo, titre, libellé), ce qui
-- laisse les séquences d'identité intactes.
-- =============================================================================

-- -----------------------------------------------------------------------------
-- Utilisateurs
-- -----------------------------------------------------------------------------
INSERT INTO utilisateur (pseudo, email, mot_de_passe_hash, nom_affichage,
                         zone_defaut_code_postal, zone_defaut_ville, zone_defaut_departement,
                         date_inscription, date_modification) VALUES
    ('marie', 'marie@exemple.fr', '$2a$12$xK/6dfjE.9XLeR0cVzX1B..O262sUqLl0dJtzvS4T6JcPBN0HaHw.',
     'Marie Dupont', '63000', 'Clermont-Ferrand', '63',
     TIMESTAMP '2026-09-01 08:00:00', TIMESTAMP '2026-09-01 08:00:00'),
    ('paul', 'paul@exemple.fr', '$2a$12$xK/6dfjE.9XLeR0cVzX1B..O262sUqLl0dJtzvS4T6JcPBN0HaHw.',
     'Paul Martin', '69003', 'Lyon', '69',
     TIMESTAMP '2026-09-15 18:30:00', TIMESTAMP '2026-09-15 18:30:00'),
    ('lucie', 'lucie@exemple.fr', '$2a$12$xK/6dfjE.9XLeR0cVzX1B..O262sUqLl0dJtzvS4T6JcPBN0HaHw.',
     'Lucie Bernard', '63200', 'Riom', '63',
     TIMESTAMP '2026-10-02 12:15:00', TIMESTAMP '2026-10-02 12:15:00'),
    ('karim', 'karim@exemple.fr', '$2a$12$xK/6dfjE.9XLeR0cVzX1B..O262sUqLl0dJtzvS4T6JcPBN0HaHw.',
     'Karim Haddad', NULL, NULL, NULL,
     TIMESTAMP '2026-10-20 21:00:00', TIMESTAMP '2026-10-20 21:00:00');

INSERT INTO utilisateur_role (utilisateur_id, role)
SELECT id, 'UTILISATEUR' FROM utilisateur;

-- -----------------------------------------------------------------------------
-- Lots
-- -----------------------------------------------------------------------------
INSERT INTO lot (titre, description, statut, donneur_id, date_creation, date_modification) VALUES
    ('Équipement de cuisine complet',
     'Tout ce qu''il faut pour une première installation : casseroles, service à café et robot.',
     'OUVERT', (SELECT id FROM utilisateur WHERE pseudo = 'marie'),
     TIMESTAMP '2026-11-10 10:00:00', TIMESTAMP '2026-11-10 10:00:00'),
    ('Tout pour bébé',
     'Notre fille a grandi : poussette, lit parapluie et chaise haute à donner ensemble.',
     'OUVERT', (SELECT id FROM utilisateur WHERE pseudo = 'paul'),
     TIMESTAMP '2026-11-12 19:00:00', TIMESTAMP '2026-11-12 19:00:00');

-- -----------------------------------------------------------------------------
-- Annonces
-- -----------------------------------------------------------------------------
INSERT INTO annonce (titre, description, etat, mode_remise, statut,
                     date_creation, date_publication, date_modification,
                     zone_code_postal, zone_ville, zone_departement, donneur_id) VALUES
    -- marie
    ('Vélo de ville à réviser',
     'Cadre acier, 3 vitesses. Freins et chaîne à changer, pneus corrects.',
     'A_REPARER', 'MAIN_PROPRE', 'PUBLIEE',
     TIMESTAMP '2026-11-20 09:00:00', TIMESTAMP '2026-11-20 09:12:00', TIMESTAMP '2026-11-21 14:03:00',
     '63000', 'Clermont-Ferrand', '63', (SELECT id FROM utilisateur WHERE pseudo = 'marie')),
    ('Table basse en chêne',
     'Table basse en chêne massif, 110 x 60 cm, quelques rayures sur le plateau.',
     'BON_ETAT', 'MAIN_PROPRE', 'PUBLIEE',
     TIMESTAMP '2026-11-05 17:00:00', TIMESTAMP '2026-11-05 17:05:00', TIMESTAMP '2026-11-05 17:05:00',
     '63000', 'Clermont-Ferrand', '63', (SELECT id FROM utilisateur WHERE pseudo = 'marie')),
    ('Lot de casseroles inox',
     'Cinq casseroles inox avec couvercles, compatibles induction.',
     'TRES_BON_ETAT', 'MAIN_PROPRE', 'PUBLIEE',
     TIMESTAMP '2026-11-10 09:30:00', TIMESTAMP '2026-11-10 09:40:00', TIMESTAMP '2026-11-10 10:00:00',
     '63000', 'Clermont-Ferrand', '63', (SELECT id FROM utilisateur WHERE pseudo = 'marie')),
    ('Service à café 12 pièces',
     'Six tasses et six sous-tasses en porcelaine blanche, aucune ébréchure.',
     'BON_ETAT', 'MAIN_PROPRE_OU_ENVOI', 'PUBLIEE',
     TIMESTAMP '2026-11-10 09:35:00', TIMESTAMP '2026-11-10 09:45:00', TIMESTAMP '2026-11-10 10:00:00',
     '63000', 'Clermont-Ferrand', '63', (SELECT id FROM utilisateur WHERE pseudo = 'marie')),
    ('Robot pâtissier',
     'Robot pâtissier 1000 W avec fouet, crochet et batteur. Bol légèrement terni.',
     'USAGE', 'MAIN_PROPRE', 'PUBLIEE',
     TIMESTAMP '2026-11-10 09:38:00', TIMESTAMP '2026-11-10 09:50:00', TIMESTAMP '2026-11-10 10:00:00',
     '63000', 'Clermont-Ferrand', '63', (SELECT id FROM utilisateur WHERE pseudo = 'marie')),
    ('Lampe de bureau articulée',
     'Lampe articulée noire, ampoule LED fournie. Envoi possible en colissimo.',
     'BON_ETAT', 'ENVOI', 'PUBLIEE',
     TIMESTAMP '2026-11-18 20:00:00', TIMESTAMP '2026-11-18 20:10:00', TIMESTAMP '2026-11-18 20:10:00',
     '63000', 'Clermont-Ferrand', '63', (SELECT id FROM utilisateur WHERE pseudo = 'marie')),
    ('Romans policiers (dix livres)',
     'Dix romans policiers en format poche, lus une fois.',
     'BON_ETAT', 'ENVOI', 'RESERVEE',
     TIMESTAMP '2026-11-02 11:00:00', TIMESTAMP '2026-11-02 11:20:00', TIMESTAMP '2026-11-15 08:00:00',
     '63000', 'Clermont-Ferrand', '63', (SELECT id FROM utilisateur WHERE pseudo = 'marie')),
    ('Machine à coudre',
     'Machine à coudre mécanique, fonctionne parfaitement, pédale incluse.',
     'TRES_BON_ETAT', 'MAIN_PROPRE', 'PUBLIEE',
     TIMESTAMP '2026-11-22 15:00:00', TIMESTAMP '2026-11-22 15:10:00', TIMESTAMP '2026-11-22 15:10:00',
     '03200', 'Vichy', '03', (SELECT id FROM utilisateur WHERE pseudo = 'marie')),
    ('Chaises de jardin pliantes',
     'Quatre chaises de jardin pliantes en métal, à repeindre. Brouillon non publié.',
     'USAGE', 'MAIN_PROPRE', 'BROUILLON',
     TIMESTAMP '2026-11-25 18:00:00', NULL, TIMESTAMP '2026-11-25 18:00:00',
     '63000', 'Clermont-Ferrand', '63', (SELECT id FROM utilisateur WHERE pseudo = 'marie')),
    -- paul
    ('Poussette canne',
     'Poussette canne légère, se plie d''une main. Habillage pluie fourni.',
     'TRES_BON_ETAT', 'MAIN_PROPRE', 'PUBLIEE',
     TIMESTAMP '2026-11-12 18:00:00', TIMESTAMP '2026-11-12 18:30:00', TIMESTAMP '2026-11-12 19:00:00',
     '69003', 'Lyon', '69', (SELECT id FROM utilisateur WHERE pseudo = 'paul')),
    ('Lit parapluie',
     'Lit parapluie avec matelas, sac de transport inclus.',
     'BON_ETAT', 'MAIN_PROPRE', 'PUBLIEE',
     TIMESTAMP '2026-11-12 18:05:00', TIMESTAMP '2026-11-12 18:35:00', TIMESTAMP '2026-11-12 19:00:00',
     '69003', 'Lyon', '69', (SELECT id FROM utilisateur WHERE pseudo = 'paul')),
    ('Chaise haute évolutive',
     'Chaise haute en bois, réglable en hauteur, tablette amovible.',
     'USAGE', 'MAIN_PROPRE', 'PUBLIEE',
     TIMESTAMP '2026-11-12 18:10:00', TIMESTAMP '2026-11-12 18:40:00', TIMESTAMP '2026-11-12 19:00:00',
     '69003', 'Lyon', '69', (SELECT id FROM utilisateur WHERE pseudo = 'paul')),
    ('Écran d''ordinateur 24 pouces',
     'Écran 24 pouces Full HD, entrées HDMI et VGA, câble d''alimentation fourni.',
     'TRES_BON_ETAT', 'MAIN_PROPRE_OU_ENVOI', 'PUBLIEE',
     TIMESTAMP '2026-11-19 08:00:00', TIMESTAMP '2026-11-19 08:15:00', TIMESTAMP '2026-11-19 08:15:00',
     '69003', 'Lyon', '69', (SELECT id FROM utilisateur WHERE pseudo = 'paul')),
    ('Clavier mécanique',
     'Clavier mécanique AZERTY, deux touches qui grincent un peu.',
     'BON_ETAT', 'ENVOI', 'PUBLIEE',
     TIMESTAMP '2026-11-19 08:20:00', TIMESTAMP '2026-11-19 08:30:00', TIMESTAMP '2026-11-19 08:30:00',
     '69003', 'Lyon', '69', (SELECT id FROM utilisateur WHERE pseudo = 'paul')),
    ('Perceuse sans fil',
     'Perceuse sans fil, batterie à remplacer, chargeur fourni.',
     'A_REPARER', 'MAIN_PROPRE', 'PUBLIEE',
     TIMESTAMP '2026-11-08 10:00:00', TIMESTAMP '2026-11-08 10:05:00', TIMESTAMP '2026-11-08 10:05:00',
     '69007', 'Lyon', '69', (SELECT id FROM utilisateur WHERE pseudo = 'paul')),
    ('Tente quatre places',
     'Tente dôme quatre places, montée deux fois, sardines complètes.',
     'BON_ETAT', 'MAIN_PROPRE', 'PUBLIEE',
     TIMESTAMP '2026-11-14 13:00:00', TIMESTAMP '2026-11-14 13:10:00', TIMESTAMP '2026-11-14 13:10:00',
     '69003', 'Lyon', '69', (SELECT id FROM utilisateur WHERE pseudo = 'paul')),
    ('Canapé trois places',
     'Canapé en tissu gris, déjà donné : annonce conservée pour l''historique.',
     'USAGE', 'MAIN_PROPRE', 'DONNEE',
     TIMESTAMP '2026-10-01 09:00:00', TIMESTAMP '2026-10-01 09:10:00', TIMESTAMP '2026-10-08 17:00:00',
     '69003', 'Lyon', '69', (SELECT id FROM utilisateur WHERE pseudo = 'paul')),
    -- lucie
    ('Jeux de société (lot de cinq)',
     'Cinq jeux de société familiaux, toutes les pièces sont présentes.',
     'TRES_BON_ETAT', 'MAIN_PROPRE_OU_ENVOI', 'PUBLIEE',
     TIMESTAMP '2026-11-16 16:00:00', TIMESTAMP '2026-11-16 16:20:00', TIMESTAMP '2026-11-16 16:20:00',
     '63200', 'Riom', '63', (SELECT id FROM utilisateur WHERE pseudo = 'lucie')),
    ('Plantes d''intérieur en pot',
     'Trois plantes vertes (monstera, pothos, sansevieria) avec leurs pots.',
     'BON_ETAT', 'MAIN_PROPRE', 'PUBLIEE',
     TIMESTAMP '2026-11-21 10:00:00', TIMESTAMP '2026-11-21 10:05:00', TIMESTAMP '2026-11-21 10:05:00',
     '63200', 'Riom', '63', (SELECT id FROM utilisateur WHERE pseudo = 'lucie')),
    ('Vêtements fille 4 ans',
     'Un sac de vêtements fille taille 4 ans : robes, pantalons, pulls.',
     'BON_ETAT', 'ENVOI', 'PUBLIEE',
     TIMESTAMP '2026-11-23 09:00:00', TIMESTAMP '2026-11-23 09:10:00', TIMESTAMP '2026-11-23 09:10:00',
     '63200', 'Riom', '63', (SELECT id FROM utilisateur WHERE pseudo = 'lucie')),
    ('Chaussures de randonnée pointure 39',
     'Chaussures de randonnée montantes, semelles encore bonnes.',
     'USAGE', 'MAIN_PROPRE_OU_ENVOI', 'PUBLIEE',
     TIMESTAMP '2026-11-17 19:00:00', TIMESTAMP '2026-11-17 19:15:00', TIMESTAMP '2026-11-17 19:15:00',
     '63200', 'Riom', '63', (SELECT id FROM utilisateur WHERE pseudo = 'lucie')),
    ('Platine vinyle',
     'Platine vinyle des années 80, le moteur tourne mais la cellule est à changer.',
     'A_REPARER', 'MAIN_PROPRE', 'PUBLIEE',
     TIMESTAMP '2026-11-24 20:00:00', TIMESTAMP '2026-11-24 20:30:00', TIMESTAMP '2026-11-24 20:30:00',
     '63200', 'Riom', '63', (SELECT id FROM utilisateur WHERE pseudo = 'lucie')),
    -- karim
    ('Four micro-ondes',
     'Micro-ondes 20 litres, plateau tournant, fonctionne bien.',
     'BON_ETAT', 'MAIN_PROPRE', 'PUBLIEE',
     TIMESTAMP '2026-11-11 12:00:00', TIMESTAMP '2026-11-11 12:10:00', TIMESTAMP '2026-11-11 12:10:00',
     '75011', 'Paris', '75', (SELECT id FROM utilisateur WHERE pseudo = 'karim')),
    ('Collection de bandes dessinées',
     'Une vingtaine d''albums de bandes dessinées franco-belges.',
     'BON_ETAT', 'ENVOI', 'PUBLIEE',
     TIMESTAMP '2026-11-13 21:00:00', TIMESTAMP '2026-11-13 21:15:00', TIMESTAMP '2026-11-13 21:15:00',
     '75011', 'Paris', '75', (SELECT id FROM utilisateur WHERE pseudo = 'karim')),
    ('Console de jeux et deux manettes',
     'Console de salon d''ancienne génération avec deux manettes et câbles.',
     'USAGE', 'MAIN_PROPRE_OU_ENVOI', 'PUBLIEE',
     TIMESTAMP '2026-11-20 18:00:00', TIMESTAMP '2026-11-20 18:20:00', TIMESTAMP '2026-11-20 18:20:00',
     '75011', 'Paris', '75', (SELECT id FROM utilisateur WHERE pseudo = 'karim')),
    ('Arbre à chat',
     'Arbre à chat 1,20 m avec griffoir et niche, un peu usé.',
     'USAGE', 'MAIN_PROPRE', 'PUBLIEE',
     TIMESTAMP '2026-11-26 08:00:00', TIMESTAMP '2026-11-26 08:05:00', TIMESTAMP '2026-11-26 08:05:00',
     '75011', 'Paris', '75', (SELECT id FROM utilisateur WHERE pseudo = 'karim')),
    ('Matériel de peinture',
     'Tubes de peinture acrylique, pinceaux et deux toiles, jamais utilisés.',
     'NEUF', 'ENVOI', 'PUBLIEE',
     TIMESTAMP '2026-11-25 14:00:00', TIMESTAMP '2026-11-25 14:10:00', TIMESTAMP '2026-11-25 14:10:00',
     '75011', 'Paris', '75', (SELECT id FROM utilisateur WHERE pseudo = 'karim')),
    ('Parasol et chaises de plage',
     'Parasol et deux chaises de plage laissés dans notre location de vacances.',
     'BON_ETAT', 'MAIN_PROPRE', 'PUBLIEE',
     TIMESTAMP '2026-11-09 11:00:00', TIMESTAMP '2026-11-09 11:10:00', TIMESTAMP '2026-11-09 11:10:00',
     '20000', 'Ajaccio', '2A', (SELECT id FROM utilisateur WHERE pseudo = 'karim'));

-- Rattachement aux lots (même donneur que le lot : invariant respecté)
UPDATE annonce SET lot_id = (SELECT id FROM lot WHERE titre = 'Équipement de cuisine complet')
WHERE titre IN ('Lot de casseroles inox', 'Service à café 12 pièces', 'Robot pâtissier');

UPDATE annonce SET lot_id = (SELECT id FROM lot WHERE titre = 'Tout pour bébé')
WHERE titre IN ('Poussette canne', 'Lit parapluie', 'Chaise haute évolutive');

-- Mots-clés des annonces
INSERT INTO annonce_mot_cle (annonce_id, mot_cle_id)
SELECT a.id, m.id
FROM (VALUES
        ('Vélo de ville à réviser', 'velo'),
        ('Vélo de ville à réviser', 'sport'),
        ('Vélo de ville à réviser', 'a-reparer'),
        ('Table basse en chêne', 'meuble'),
        ('Table basse en chêne', 'decoration'),
        ('Lot de casseroles inox', 'cuisine'),
        ('Lot de casseroles inox', 'vaisselle'),
        ('Service à café 12 pièces', 'cuisine'),
        ('Service à café 12 pièces', 'vaisselle'),
        ('Robot pâtissier', 'cuisine'),
        ('Robot pâtissier', 'electromenager'),
        ('Lampe de bureau articulée', 'luminaire'),
        ('Lampe de bureau articulée', 'bureau'),
        ('Romans policiers (dix livres)', 'livre'),
        ('Machine à coudre', 'loisirs-creatifs'),
        ('Chaises de jardin pliantes', 'jardin'),
        ('Poussette canne', 'puericulture'),
        ('Poussette canne', 'enfant'),
        ('Lit parapluie', 'puericulture'),
        ('Lit parapluie', 'enfant'),
        ('Lit parapluie', 'literie'),
        ('Chaise haute évolutive', 'puericulture'),
        ('Chaise haute évolutive', 'enfant'),
        ('Écran d''ordinateur 24 pouces', 'informatique'),
        ('Écran d''ordinateur 24 pouces', 'electronique'),
        ('Clavier mécanique', 'informatique'),
        ('Perceuse sans fil', 'bricolage'),
        ('Perceuse sans fil', 'outillage'),
        ('Perceuse sans fil', 'a-reparer'),
        ('Tente quatre places', 'camping'),
        ('Tente quatre places', 'sport'),
        ('Canapé trois places', 'meuble'),
        ('Jeux de société (lot de cinq)', 'jeu-de-societe'),
        ('Jeux de société (lot de cinq)', 'jouet'),
        ('Jeux de société (lot de cinq)', 'enfant'),
        ('Plantes d''intérieur en pot', 'plante'),
        ('Plantes d''intérieur en pot', 'decoration'),
        ('Vêtements fille 4 ans', 'vetement'),
        ('Vêtements fille 4 ans', 'enfant'),
        ('Chaussures de randonnée pointure 39', 'chaussures'),
        ('Chaussures de randonnée pointure 39', 'sport'),
        ('Platine vinyle', 'hifi'),
        ('Platine vinyle', 'musique'),
        ('Platine vinyle', 'a-reparer'),
        ('Four micro-ondes', 'electromenager'),
        ('Four micro-ondes', 'cuisine'),
        ('Collection de bandes dessinées', 'bd'),
        ('Collection de bandes dessinées', 'livre'),
        ('Console de jeux et deux manettes', 'jeux-video'),
        ('Console de jeux et deux manettes', 'electronique'),
        ('Arbre à chat', 'animaux'),
        ('Matériel de peinture', 'loisirs-creatifs'),
        ('Parasol et chaises de plage', 'jardin')
     ) AS t (titre, libelle)
JOIN annonce a ON a.titre = t.titre
JOIN mot_cle m ON m.libelle = t.libelle;

-- -----------------------------------------------------------------------------
-- Recherches sauvegardées
-- -----------------------------------------------------------------------------
INSERT INTO recherche_sauvegardee (nom, proprietaire_id, critere_departement, critere_mode_remise,
                                   notifications_activees, date_creation, date_modification,
                                   derniere_verification) VALUES
    ('Vélos dans le Puy-de-Dôme', (SELECT id FROM utilisateur WHERE pseudo = 'lucie'), '63', NULL,
     TRUE, TIMESTAMP '2026-11-01 10:00:00', TIMESTAMP '2026-11-01 10:00:00', TIMESTAMP '2026-11-20 09:12:00'),
    ('Informatique par envoi', (SELECT id FROM utilisateur WHERE pseudo = 'karim'), NULL, 'ENVOI',
     TRUE, TIMESTAMP '2026-11-01 11:00:00', TIMESTAMP '2026-11-01 11:00:00', TIMESTAMP '2026-11-19 08:30:00');

INSERT INTO recherche_mot_cle (recherche_id, libelle)
SELECT id, 'velo' FROM recherche_sauvegardee WHERE nom = 'Vélos dans le Puy-de-Dôme';

INSERT INTO recherche_mot_cle (recherche_id, libelle)
SELECT id, 'informatique' FROM recherche_sauvegardee WHERE nom = 'Informatique par envoi';

-- -----------------------------------------------------------------------------
-- Conversation : lucie s'intéresse au vélo de marie
-- -----------------------------------------------------------------------------
INSERT INTO conversation (annonce_id, initiateur_id, destinataire_id, date_creation, dernier_message_le) VALUES
    ((SELECT id FROM annonce WHERE titre = 'Vélo de ville à réviser'),
     (SELECT id FROM utilisateur WHERE pseudo = 'lucie'),
     (SELECT id FROM utilisateur WHERE pseudo = 'marie'),
     TIMESTAMP '2026-11-21 18:00:00', TIMESTAMP '2026-11-21 19:30:00');

INSERT INTO message (conversation_id, auteur_id, contenu, date_envoi, lu) VALUES
    ((SELECT id FROM conversation), (SELECT id FROM utilisateur WHERE pseudo = 'lucie'),
     'Bonjour, le vélo est-il toujours disponible ? Je peux passer samedi matin.',
     TIMESTAMP '2026-11-21 18:00:00', TRUE),
    ((SELECT id FROM conversation), (SELECT id FROM utilisateur WHERE pseudo = 'marie'),
     'Bonjour Lucie, oui il est disponible. Samedi 10 h vous convient ?',
     TIMESTAMP '2026-11-21 19:00:00', TRUE),
    ((SELECT id FROM conversation), (SELECT id FROM utilisateur WHERE pseudo = 'lucie'),
     'Parfait, à samedi 10 h. Merci !',
     TIMESTAMP '2026-11-21 19:30:00', FALSE);

-- -----------------------------------------------------------------------------
-- Notifications déjà émises
-- -----------------------------------------------------------------------------
INSERT INTO notification (destinataire_id, type, annonce_id, recherche_id, date_creation, lue) VALUES
    ((SELECT id FROM utilisateur WHERE pseudo = 'lucie'), 'NOUVELLE_ANNONCE_RECHERCHE',
     (SELECT id FROM annonce WHERE titre = 'Vélo de ville à réviser'),
     (SELECT id FROM recherche_sauvegardee WHERE nom = 'Vélos dans le Puy-de-Dôme'),
     TIMESTAMP '2026-11-20 09:12:00', TRUE),
    ((SELECT id FROM utilisateur WHERE pseudo = 'karim'), 'NOUVELLE_ANNONCE_RECHERCHE',
     (SELECT id FROM annonce WHERE titre = 'Clavier mécanique'),
     (SELECT id FROM recherche_sauvegardee WHERE nom = 'Informatique par envoi'),
     TIMESTAMP '2026-11-19 08:30:00', FALSE),
    ((SELECT id FROM utilisateur WHERE pseudo = 'karim'), 'NOUVELLE_ANNONCE_RECHERCHE',
     (SELECT id FROM annonce WHERE titre = 'Écran d''ordinateur 24 pouces'),
     (SELECT id FROM recherche_sauvegardee WHERE nom = 'Informatique par envoi'),
     TIMESTAMP '2026-11-19 08:15:00', FALSE);

INSERT INTO notification (destinataire_id, type, conversation_id, date_creation, lue) VALUES
    ((SELECT id FROM utilisateur WHERE pseudo = 'marie'), 'NOUVEAU_MESSAGE',
     (SELECT id FROM conversation), TIMESTAMP '2026-11-21 19:30:00', FALSE);
