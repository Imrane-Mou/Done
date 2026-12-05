-- =============================================================================
-- V4 : réservation d'une annonce « pour » quelqu'un, et notification du bénéficiaire.
-- =============================================================================

ALTER TABLE annonce ADD COLUMN reservataire_id BIGINT;
-- Si le compte du bénéficiaire disparaît, l'annonce reste réservée, sans bénéficiaire.
ALTER TABLE annonce ADD CONSTRAINT fk_annonce_reservataire
    FOREIGN KEY (reservataire_id) REFERENCES utilisateur (id) ON DELETE SET NULL;
CREATE INDEX idx_annonce_reservataire ON annonce (reservataire_id);

ALTER TABLE notification DROP CONSTRAINT ck_notification_type;
ALTER TABLE notification DROP CONSTRAINT ck_notification_cible;
ALTER TABLE notification ADD CONSTRAINT ck_notification_type
    CHECK (type IN ('NOUVELLE_ANNONCE_RECHERCHE', 'NOUVEAU_MESSAGE', 'ANNONCE_RESERVEE'));
ALTER TABLE notification ADD CONSTRAINT ck_notification_cible CHECK (
    (type = 'NOUVELLE_ANNONCE_RECHERCHE' AND annonce_id IS NOT NULL AND recherche_id IS NOT NULL)
    OR (type = 'NOUVEAU_MESSAGE' AND conversation_id IS NOT NULL)
    OR (type = 'ANNONCE_RESERVEE' AND annonce_id IS NOT NULL));
