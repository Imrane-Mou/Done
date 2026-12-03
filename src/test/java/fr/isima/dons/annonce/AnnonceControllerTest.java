package fr.isima.dons.annonce;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(AnnonceController.class)
@WithMockUser
class AnnonceControllerTest {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private AnnonceRepository annonceRepository;

	@Test
	void shouldReturnAllAnnoncesAsJson() throws Exception {
		given(annonceRepository.findAll()).willReturn(List.of(
				new Annonce("Velo enfant", "Velo 16 pouces, roues stabilisatrices", Etat.BON_ETAT),
				new Annonce("Table basse", "Table en chene", Etat.USE)));

		mockMvc.perform(get("/annonces").accept(MediaType.APPLICATION_JSON))
				.andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.length()").value(2))
				.andExpect(jsonPath("$[0].titre").value("Velo enfant"))
				.andExpect(jsonPath("$[1].etat").value("USE"));
	}

	@Test
	void shouldReturnEmptyListWhenNoAnnonce() throws Exception {
		given(annonceRepository.findAll()).willReturn(List.of());

		mockMvc.perform(get("/annonces").accept(MediaType.APPLICATION_JSON))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(0));
	}

	@Test
	void shouldReturnAnnonceById() throws Exception {
		given(annonceRepository.findById(1L)).willReturn(Optional.of(
				new Annonce("Velo enfant", "Velo 16 pouces", Etat.BON_ETAT)));

		mockMvc.perform(get("/annonces/1").accept(MediaType.APPLICATION_JSON))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.titre").value("Velo enfant"))
				.andExpect(jsonPath("$.etat").value("BON_ETAT"));
	}

	@Test
	void shouldReturn404WhenAnnonceDoesNotExist() throws Exception {
		given(annonceRepository.findById(99L)).willReturn(Optional.empty());

		mockMvc.perform(get("/annonces/99").accept(MediaType.APPLICATION_JSON))
				.andExpect(status().isNotFound());

		then(annonceRepository).should().findById(99L);
	}

	@Test
	void shouldCreateAnnonce() throws Exception {
		Annonce saved = new Annonce("Table basse", "Table en chene", Etat.USE);
		ReflectionTestUtils.setField(saved, "id", 1L);
		given(annonceRepository.save(any(Annonce.class))).willReturn(saved);

		mockMvc.perform(post("/annonces").with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"titre": "Table basse", "description": "Table en chene", "etat": "USE"}
						"""))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", "http://localhost/annonces/1"))
				.andExpect(jsonPath("$.titre").value("Table basse"));
	}

	@Test
	void shouldReturn400WhenTitreIsBlank() throws Exception {
		mockMvc.perform(post("/annonces").with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"titre": "  ", "description": "Table en chene", "etat": "USE"}
						"""))
				.andExpect(status().isBadRequest());

		then(annonceRepository).should(never()).save(any());
	}
}
