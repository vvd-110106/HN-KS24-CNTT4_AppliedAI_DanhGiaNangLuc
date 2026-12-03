package vn.rikkei.libra;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import vn.rikkei.libra.book.Book;
import vn.rikkei.libra.book.BookRepository;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class LoanBorrowTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private BookRepository bookRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void muonSachTraDueDateBangBorrowedAtCong14Ngay() throws Exception {
        Book availableBook = bookRepository.findByAvailableCopiesGreaterThanOrderByIdAsc(0)
                .stream()
                .findFirst()
                .orElseThrow();

        String body = """
                {
                  "bookId": %d,
                  "readerEmail": "test.reader@example.com"
                }
                """.formatted(availableBook.getId());

        String responseJson = mvc.perform(post("/api/loans")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        JsonNode json = objectMapper.readTree(responseJson);
        LocalDate borrowedAt = LocalDate.parse(json.get("borrowedAt").asText());
        LocalDate dueDate = LocalDate.parse(json.get("dueDate").asText());

        assertEquals(borrowedAt.plusDays(14), dueDate);
    }
}
