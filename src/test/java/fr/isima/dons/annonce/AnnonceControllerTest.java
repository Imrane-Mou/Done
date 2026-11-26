package fr.isima.dons.annonce;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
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
}
