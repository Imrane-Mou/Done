-- =============================================================================
-- V903 : reprise V7 du jeu de démonstration, chargée UNIQUEMENT en profil « dev »,
-- comme V900. V7 reprend les données existantes au moment où elle s'applique ; or le
-- jeu de démonstration est inséré après elle (V900). On lui applique ici la même
-- reprise, sans modifier V900 : date du don des annonces données, clé d'unicité des
-- notifications de message non lues.
-- =============================================================================

UPDATE annonce SET date_don = date_modification
WHERE statut = 'DONNEE' AND date_don IS NULL;

UPDATE notification SET conversation_non_lue_id = conversation_id
WHERE type = 'NOUVEAU_MESSAGE' AND lue = FALSE AND conversation_non_lue_id IS NULL;
