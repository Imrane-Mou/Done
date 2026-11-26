package fr.isima.dons.annonce;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/annonces")
public class AnnonceController {

	private final AnnonceRepository annonceRepository;

	public AnnonceController(AnnonceRepository annonceRepository) {
		this.annonceRepository = annonceRepository;
	}

	@GetMapping
	public List<Annonce> findAll() {
		return annonceRepository.findAll();
	}
}
