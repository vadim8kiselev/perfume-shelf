package dev.perfumeshelf.offers;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(QuoteController.class)
class QuoteControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean Offers offers;

    @Test void showsTransparentCurrentPrice() throws Exception {
        when(offers.find("sample")).thenReturn(Optional.of(new Offers.Offer("sample", "Demo", 5000, 5500, 5500, "USD")));
        mvc.perform(get("/api/offers/sample"))
            .andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.costCents").value(5000))
            .andExpect(jsonPath("$.marketCents").value(5500))
            .andExpect(jsonPath("$.amountCents").value(5500));
    }

    @Test void unknownOfferReturnsNotFound() throws Exception {
        when(offers.find("missing")).thenReturn(Optional.empty());
        mvc.perform(get("/api/offers/missing")).andExpect(status().isNotFound());
    }
}
