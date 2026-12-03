package fr.isima.web.dons.web.messagerie;

import jakarta.validation.constraints.NotBlank;
import org.hibernate.validator.constraints.Length;

/** Corps de {@code POST /conversations/{id}/messages}. */
public class NouveauMessage {

    @NotBlank
    @Length(min = 1, max = 2000)
    private String contenu;

    public String getContenu() {
        return contenu;
    }

    public void setContenu(String contenu) {
        this.contenu = contenu;
    }
}
