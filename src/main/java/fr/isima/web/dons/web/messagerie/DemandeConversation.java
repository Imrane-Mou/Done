package fr.isima.web.dons.web.messagerie;

/**
 * Corps de {@code POST /conversations} : le sujet, une annonce <b>ou</b> un lot.
 * (Classe à setters : liaison de formulaire et propriétés HAL-FORMS inscriptibles.)
 */
public class DemandeConversation {

    private Long annonceId;
    private Long lotId;

    public Long getAnnonceId() {
        return annonceId;
    }

    public void setAnnonceId(Long annonceId) {
        this.annonceId = annonceId;
    }

    public Long getLotId() {
        return lotId;
    }

    public void setLotId(Long lotId) {
        this.lotId = lotId;
    }
}
