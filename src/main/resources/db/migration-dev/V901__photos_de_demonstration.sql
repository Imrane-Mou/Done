-- =============================================================================
-- V901 : photos du jeu de démonstration — chargées UNIQUEMENT en profil « dev »,
-- comme V900. Une photo par annonce, sauf la « Poussette canne » (aperçu d'une
-- annonce sans photo). Crédits et licences : db/demo-photos/CREDITS.md.
--
-- Les octets sont lus depuis le classpath par FILE_READ, fonction propre à H2 :
-- le profil dev utilise toujours H2 (la production ne charge pas migration-dev).
-- Les annonces sont désignées par leur titre (clé naturelle), comme dans V900.
-- =============================================================================

CREATE TABLE photo_demo (
    titre   VARCHAR(120) NOT NULL,
    fichier VARCHAR(60)  NOT NULL
);

INSERT INTO photo_demo (titre, fichier) VALUES
    ('Vélo de ville à réviser', 'velo.jpg'),
    ('Table basse en chêne', 'table-basse.jpg'),
    ('Lot de casseroles inox', 'casseroles.jpg'),
    ('Service à café 12 pièces', 'service-cafe.jpg'),
    ('Robot pâtissier', 'robot-patissier.jpg'),
    ('Lampe de bureau articulée', 'lampe-bureau.jpg'),
    ('Romans policiers (dix livres)', 'romans-policiers.jpg'),
    ('Machine à coudre', 'machine-a-coudre.jpg'),
    ('Chaises de jardin pliantes', 'chaises-jardin.jpg'),
    ('Lit parapluie', 'lit-parapluie.jpg'),
    ('Chaise haute évolutive', 'chaise-haute.jpg'),
    ('Écran d''ordinateur 24 pouces', 'ecran.jpg'),
    ('Clavier mécanique', 'clavier.jpg'),
    ('Perceuse sans fil', 'perceuse.jpg'),
    ('Tente quatre places', 'tente.jpg'),
    ('Canapé trois places', 'canape.jpg'),
    ('Jeux de société (lot de cinq)', 'jeux-societe.jpg'),
    ('Plantes d''intérieur en pot', 'plantes.jpg'),
    ('Vêtements fille 4 ans', 'vetements.jpg'),
    ('Chaussures de randonnée pointure 39', 'chaussures-randonnee.jpg'),
    ('Platine vinyle', 'platine-vinyle.jpg'),
    ('Four micro-ondes', 'micro-ondes.jpg'),
    ('Collection de bandes dessinées', 'bandes-dessinees.jpg'),
    ('Console de jeux et deux manettes', 'console.jpg'),
    ('Arbre à chat', 'arbre-a-chat.jpg'),
    ('Matériel de peinture', 'peinture.jpg'),
    ('Parasol et chaises de plage', 'parasol.jpg');

INSERT INTO photo (annonce_id, format, taille, date_ajout)
SELECT a.id, 'JPEG', OCTET_LENGTH(FILE_READ('classpath:/db/demo-photos/' || d.fichier)), a.date_creation
FROM annonce a JOIN photo_demo d ON d.titre = a.titre;

INSERT INTO photo_contenu (photo_id, octets)
SELECT p.id, FILE_READ('classpath:/db/demo-photos/' || d.fichier)
FROM photo p
JOIN annonce a ON a.id = p.annonce_id
JOIN photo_demo d ON d.titre = a.titre;

DROP TABLE photo_demo;
