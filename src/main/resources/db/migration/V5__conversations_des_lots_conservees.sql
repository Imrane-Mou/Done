-- =============================================================================
-- V5 : un lot n'est plus supprimé mais retiré (DELETE /lots/{id} le passe au statut
-- RETIRE, comme une annonce). Les conversations dont il est le sujet appartiennent
-- aussi aux demandeurs : elles ne doivent jamais disparaître avec lui. La suppression
-- en cascade de V1 est remplacée par une clé étrangère simple : la base refuse de
-- supprimer un lot qui a des conversations.
-- =============================================================================

ALTER TABLE conversation DROP CONSTRAINT fk_conversation_lot;
ALTER TABLE conversation ADD CONSTRAINT fk_conversation_lot FOREIGN KEY (lot_id) REFERENCES lot (id);
