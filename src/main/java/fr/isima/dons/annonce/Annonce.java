package fr.isima.dons.annonce;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

@Entity
public class Annonce {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private String titre;

	private String description;

	@Enumerated(EnumType.STRING)
	private Etat etat;

	protected Annonce() {
	}

	public Annonce(String titre, String description, Etat etat) {
		this.titre = titre;
		this.description = description;
		this.etat = etat;
	}

	public Long getId() {
		return id;
	}

	public String getTitre() {
		return titre;
	}

	public String getDescription() {
		return description;
	}

	public Etat getEtat() {
		return etat;
	}
}
