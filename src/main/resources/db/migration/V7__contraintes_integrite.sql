-- =============================================================================
-- V7 : contraintes d'intégrité sur les tables existantes, et date du don.
--
-- Règles jusqu'ici garanties par le seul code Java, désormais aussi par la base :
--   * le destinataire d'une conversation est le donneur de son sujet (annonce ou lot) ;
--   * une annonce ne rejoint qu'un lot de son propre donneur ;
--   * un bénéficiaire n'est désigné que sur une annonce réservée (puis donnée ou
--     retirée), et ce n'est jamais le donneur ;
--   * au plus une notification « nouveau message » non lue par conversation et par
--     destinataire, même quand deux messages partent au même instant.
-- Et une colonne justifiée par une fonctionnalité : la date du don, preuve durable
-- qu'un don a eu lieu (condition d'un avis), que le retrait de l'annonce n'efface pas.
--
-- Les trois premières règles ont toujours été appliquées par le code : les données
-- existantes les respectent, sinon la migration échoue (incohérence à examiner, pas à
-- corriger à l'aveugle). Des notifications en double ont pu naître d'envois
-- simultanés : elles sont marquées lues avant la pose de la contrainte. Rien n'est
-- supprimé ; chaque colonne ajoutée est facultative, si bien que les insertions écrites
-- avant V7 (jeu de données de développement V900) restent valides.
-- =============================================================================

-- -----------------------------------------------------------------------------
-- Clés étrangères composites « même donneur ». Une clé étrangère ne peut viser que
-- des colonnes déclarées uniques : (id, donneur_id) l'est, puisque id l'est déjà.
-- -----------------------------------------------------------------------------
ALTER TABLE annonce ADD CONSTRAINT uk_annonce_id_donneur UNIQUE (id, donneur_id);
ALTER TABLE lot ADD CONSTRAINT uk_lot_id_donneur UNIQUE (id, donneur_id);

-- Le destinataire d'une conversation est le donneur de son sujet. Avec l'unicité
-- (sujet, initiateur) et l'interdiction de converser avec soi-même, deux membres ont
-- au plus une conversation par sujet, quel que soit celui qui l'ouvre : le couple
-- (sujet, demandeur) en est la représentation canonique, le donneur s'en déduit.
-- Ces clés remplacent les clés simples de V1 et V5, qu'elles impliquent.
ALTER TABLE conversation DROP CONSTRAINT fk_conversation_annonce;
ALTER TABLE conversation ADD CONSTRAINT fk_conversation_annonce_donneur
    FOREIGN KEY (annonce_id, destinataire_id) REFERENCES annonce (id, donneur_id);
ALTER TABLE conversation DROP CONSTRAINT fk_conversation_lot;
ALTER TABLE conversation ADD CONSTRAINT fk_conversation_lot_donneur
    FOREIGN KEY (lot_id, destinataire_id) REFERENCES lot (id, donneur_id);

-- Une annonce ne rejoint qu'un lot de son propre donneur. Depuis V5, un lot n'est
-- plus supprimé mais retiré : l'action ON DELETE SET NULL de V1 n'a plus d'usage, et
-- une clé composite ne pourrait d'ailleurs pas l'appliquer (donneur_id est
-- obligatoire). La base refuse donc de supprimer un lot qui contient des annonces.
ALTER TABLE annonce DROP CONSTRAINT fk_annonce_lot;
ALTER TABLE annonce ADD CONSTRAINT fk_annonce_lot_donneur
    FOREIGN KEY (lot_id, donneur_id) REFERENCES lot (id, donneur_id);

-- -----------------------------------------------------------------------------
-- Bénéficiaire désigné (V4) : seulement à partir de la réservation, jamais le donneur.
-- -----------------------------------------------------------------------------
ALTER TABLE annonce ADD CONSTRAINT ck_annonce_reservataire CHECK (
    reservataire_id IS NULL
    OR (statut IN ('RESERVEE', 'DONNEE', 'RETIREE') AND reservataire_id <> donneur_id));

-- -----------------------------------------------------------------------------
-- Date du don, posée au passage à DONNEE. Un avis exige un don effectué ; le statut
-- seul n'en garde pas la preuve, puisque le donneur peut ensuite retirer l'annonce.
-- Annonces déjà données : leur dernière modification est la meilleure approximation
-- disponible. Une annonce retirée après son don, avant cette migration, reste sans
-- date : rien n'indique plus qu'elle avait été donnée.
-- La base vérifie qu'une date de don ne figure que sur une annonce donnée (ou retirée
-- ensuite) ; la réciproque est garantie par le code (Annonce.changerStatut).
-- -----------------------------------------------------------------------------
ALTER TABLE annonce ADD COLUMN date_don TIMESTAMP(6);
UPDATE annonce SET date_don = date_modification WHERE statut = 'DONNEE';
ALTER TABLE annonce ADD CONSTRAINT ck_annonce_date_don
    CHECK (date_don IS NULL OR statut IN ('DONNEE', 'RETIREE'));

-- -----------------------------------------------------------------------------
-- Au plus une notification « nouveau message » non lue par conversation et par
-- destinataire. Un index unique partiel (WHERE lue = FALSE) l'exprimerait en
-- PostgreSQL, mais H2 n'en a pas. D'où conversation_non_lue_id : égale à
-- conversation_id tant que la notification n'est pas lue, NULL ensuite. L'unicité
-- ignore les NULL : elle ne porte que sur les notifications non lues.
-- -----------------------------------------------------------------------------
ALTER TABLE notification ADD COLUMN conversation_non_lue_id BIGINT;

-- Doublons nés d'envois simultanés : seule la plus récente reste non lue.
UPDATE notification SET lue = TRUE, version = version + 1
WHERE type = 'NOUVEAU_MESSAGE' AND lue = FALSE
  AND EXISTS (SELECT 1 FROM notification recente
              WHERE recente.type = 'NOUVEAU_MESSAGE' AND recente.lue = FALSE
                AND recente.destinataire_id = notification.destinataire_id
                AND recente.conversation_id = notification.conversation_id
                AND recente.id > notification.id);

UPDATE notification SET conversation_non_lue_id = conversation_id
WHERE type = 'NOUVEAU_MESSAGE' AND lue = FALSE;

-- La clé ne figure que sur une notification de message non lue, et vaut alors sa
-- conversation : une notification lue ne bloque jamais la suivante. La réciproque
-- (toute notification de message non lue porte sa clé) est garantie par le code
-- (Notification.nouveauMessage) et par la reprise ci-dessus ; la base ne l'exige pas,
-- pour que les insertions écrites avant V7 (jeu de données V900) restent valides.
ALTER TABLE notification ADD CONSTRAINT ck_notification_conversation_non_lue CHECK (
    conversation_non_lue_id IS NULL
    OR (type = 'NOUVEAU_MESSAGE' AND lue = FALSE AND conversation_non_lue_id = conversation_id));
ALTER TABLE notification ADD CONSTRAINT uk_notification_destinataire_conversation_non_lue
    UNIQUE (destinataire_id, conversation_non_lue_id);
