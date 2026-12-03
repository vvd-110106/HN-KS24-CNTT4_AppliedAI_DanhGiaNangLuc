package vn.rikkei.libra;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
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
class LoanReturnTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private BookRepository bookRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void muonRoiTraCapNhatAvailableCopiesVaXuLyLoiDung() throws Exception {
        Book book = bookRepository.findByAvailableCopiesGreaterThanOrderByIdAsc(0)
                .stream()
                .findFirst()
                .orElseThrow();
        long bookId = book.getId();
        int initialCopies = book.getAvailableCopies();

        String borrowBody = """
                {
                  "bookId": %d,
                  "readerEmail": "return.test@example.com"
                }
                """.formatted(bookId);

        // 1. Mượn sách -> availableCopies giảm 1
        String borrowJson = mvc.perform(post("/api/loans")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(borrowBody))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long loanId = objectMapper.readTree(borrowJson).get("id").asLong();

        mvc.perform(get("/api/books/{id}", bookId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableCopies").value(initialCopies - 1));

        // 2. Trả sách -> returnedAt = hôm nay, availableCopies về đúng ban đầu
        String returnJson = mvc.perform(post("/api/loans/{id}/return", loanId))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode returnNode = objectMapper.readTree(returnJson);
        assertEquals(LocalDate.now(), LocalDate.parse(returnNode.get("returnedAt").asText()));

        mvc.perform(get("/api/books/{id}", bookId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableCopies").value(initialCopies));

        // 3. Trả lần hai -> 409 ALREADY_RETURNED và availableCopies không tăng thêm
        mvc.perform(post("/api/loans/{id}/return", loanId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("ALREADY_RETURNED"));

        mvc.perform(get("/api/books/{id}", bookId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableCopies").value(initialCopies));

        // 4. id không tồn tại -> 404 NOT_FOUND
        mvc.perform(post("/api/loans/{id}/return", 999999L))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }
}
