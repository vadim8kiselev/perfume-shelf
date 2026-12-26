package dev.perfumeshelf.offers;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@org.springframework.context.annotation.Import(dev.perfumeshelf.identity.DemoSecurity.class)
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

    @Test void returnsHistoricalObservations() throws Exception {
        when(offers.history("sample", 1)).thenReturn(List.of(new Offers.PriceObservation(
            "Demo", OffsetDateTime.parse("2026-12-15T12:00:00Z"), 5000, 5500, "USD")));
        mvc.perform(get("/api/offers/sample/history").param("limit", "1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].seller").value("Demo"))
            .andExpect(jsonPath("$[0].marketCents").value(5500));
    }

    @Test void limitsHistoryBeforeQuery() throws Exception {
        mvc.perform(get("/api/offers/sample/history").param("limit", "101")).andExpect(status().isBadRequest());
        verifyNoInteractions(offers);
    }

    @Test void unknownOfferReturnsNotFound() throws Exception {
        when(offers.find("missing")).thenReturn(Optional.empty());
        mvc.perform(get("/api/offers/missing")).andExpect(status().isNotFound());
    }
}
