-- =============================================================================
-- V902 : catégories des annonces du jeu de démonstration — chargées UNIQUEMENT en
-- profil « dev », comme V900. La migration V6 a placé toutes les annonces existantes
-- dans « Divers » ; on les classe ici d'après leur titre (clé naturelle de V900),
-- sans modifier V900. Les annonces non citées restent dans « Divers ».
-- =============================================================================

UPDATE annonce SET categorie_id = (
    SELECT c.id
    FROM (VALUES
            ('Vélo de ville à réviser', 'Sport et vélo'),
            ('Table basse en chêne', 'Meubles'),
            ('Lot de casseroles inox', 'Cuisine et vaisselle'),
            ('Service à café 12 pièces', 'Cuisine et vaisselle'),
            ('Robot pâtissier', 'Électroménager'),
            ('Lampe de bureau articulée', 'Décoration et luminaires'),
            ('Romans policiers (dix livres)', 'Livres et BD'),
            ('Machine à coudre', 'Loisirs créatifs'),
            ('Chaises de jardin pliantes', 'Jardin et plantes'),
            ('Poussette canne', 'Puériculture'),
            ('Lit parapluie', 'Puériculture'),
            ('Chaise haute évolutive', 'Puériculture'),
            ('Écran d''ordinateur 24 pouces', 'Informatique'),
            ('Clavier mécanique', 'Informatique'),
            ('Perceuse sans fil', 'Bricolage et outillage'),
            ('Tente quatre places', 'Sport et vélo'),
            ('Canapé trois places', 'Meubles'),
            ('Jeux de société (lot de cinq)', 'Jeux et jouets'),
            ('Plantes d''intérieur en pot', 'Jardin et plantes'),
            ('Vêtements fille 4 ans', 'Vêtements enfant'),
            ('Chaussures de randonnée pointure 39', 'Chaussures et accessoires'),
            ('Platine vinyle', 'Image et son'),
            ('Four micro-ondes', 'Électroménager'),
            ('Collection de bandes dessinées', 'Livres et BD'),
            ('Console de jeux et deux manettes', 'Jeux vidéo'),
            ('Arbre à chat', 'Animaux'),
            ('Matériel de peinture', 'Loisirs créatifs'),
            ('Parasol et chaises de plage', 'Jardin et plantes')
         ) AS t (titre, categorie)
    JOIN categorie c ON c.nom = t.categorie
    WHERE t.titre = annonce.titre)
WHERE titre IN ('Vélo de ville à réviser', 'Table basse en chêne', 'Lot de casseroles inox',
                'Service à café 12 pièces', 'Robot pâtissier', 'Lampe de bureau articulée',
                'Romans policiers (dix livres)', 'Machine à coudre', 'Chaises de jardin pliantes',
                'Poussette canne', 'Lit parapluie', 'Chaise haute évolutive',
                'Écran d''ordinateur 24 pouces', 'Clavier mécanique', 'Perceuse sans fil',
                'Tente quatre places', 'Canapé trois places', 'Jeux de société (lot de cinq)',
                'Plantes d''intérieur en pot', 'Vêtements fille 4 ans',
                'Chaussures de randonnée pointure 39', 'Platine vinyle', 'Four micro-ondes',
                'Collection de bandes dessinées', 'Console de jeux et deux manettes', 'Arbre à chat',
                'Matériel de peinture', 'Parasol et chaises de plage');
