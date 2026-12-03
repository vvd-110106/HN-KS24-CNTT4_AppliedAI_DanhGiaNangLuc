package vn.rikkei.libra;

import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Sort;
import org.springframework.test.web.servlet.MockMvc;
import vn.rikkei.libra.book.Book;
import vn.rikkei.libra.book.BookRepository;

@SpringBootTest
@AutoConfigureMockMvc
class BookSearchTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private BookRepository bookRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void timKiemTheoKeywordKhongPhanBietHoaThuongVaKetHopGenre() throws Exception {
        List<Book> allBooks = bookRepository.findAll(Sort.by("id"));
        long expectedHolmesCount = countMatching(allBooks, null, "holmes");
        long expectedHawkingCount = countMatching(allBooks, null, "hawking");
        long expectedScienceHawkingCount = countMatching(allBooks, "SCIENCE", "hawking");
        long expectedNovelHawkingCount = countMatching(allBooks, "NOVEL", "hawking");

        // 1. keyword=holmes & keyword=HOLMES (tìm theo tên sách, không phân biệt hoa thường)
        String holmesLowerJson = mvc.perform(get("/api/books").param("keyword", "holmes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(expectedHolmesCount))
                .andExpect(jsonPath("$.content", hasSize(greaterThan(0))))
                .andReturn().getResponse().getContentAsString();

        String holmesUpperJson = mvc.perform(get("/api/books").param("keyword", "HOLMES"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(expectedHolmesCount))
                .andReturn().getResponse().getContentAsString();

        assertEquals(holmesLowerJson, holmesUpperJson);
        assertMatchesAndSortedById(holmesLowerJson, null, "holmes");

        // 2. keyword=hawking (tìm theo tên tác giả, không phân biệt hoa thường)
        String hawkingJson = mvc.perform(get("/api/books").param("keyword", "hawking"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(expectedHawkingCount))
                .andExpect(jsonPath("$.content", hasSize(greaterThan(0))))
                .andReturn().getResponse().getContentAsString();
        assertMatchesAndSortedById(hawkingJson, null, "hawking");

        // 3. keyword null / rỗng trả đủ danh sách
        String withoutKeywordJson = mvc.perform(get("/api/books").param("size", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(allBooks.size()))
                .andExpect(jsonPath("$.content", hasSize(allBooks.size())))
                .andReturn().getResponse().getContentAsString();

        String emptyKeywordJson = mvc.perform(get("/api/books").param("keyword", "").param("size", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(allBooks.size()))
                .andExpect(jsonPath("$.content", hasSize(allBooks.size())))
                .andReturn().getResponse().getContentAsString();

        assertEquals(withoutKeywordJson, emptyKeywordJson);

        // 4. Kết hợp genre + keyword + phân trang, sắp theo id
        String scienceHawkingJson = mvc.perform(get("/api/books")
                        .param("genre", "science")
                        .param("keyword", "hawking")
                        .param("page", "0")
                        .param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(expectedScienceHawkingCount))
                .andExpect(jsonPath("$.size").value(1))
                .andExpect(jsonPath("$.content", hasSize(expectedScienceHawkingCount > 0 ? 1 : 0)))
                .andReturn().getResponse().getContentAsString();
        assertMatchesAndSortedById(scienceHawkingJson, "SCIENCE", "hawking");

        mvc.perform(get("/api/books").param("genre", "NOVEL").param("keyword", "hawking"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(expectedNovelHawkingCount));
    }

    private long countMatching(List<Book> books, String genre, String kw) {
        String lowerKw = kw.toLowerCase(Locale.ROOT);
        return books.stream()
                .filter(b -> genre == null || genre.equals(b.getGenre()))
                .filter(b -> b.getTitle().toLowerCase(Locale.ROOT).contains(lowerKw)
                        || b.getAuthor().toLowerCase(Locale.ROOT).contains(lowerKw))
                .count();
    }

    private void assertMatchesAndSortedById(String json, String expectedGenre, String kw) throws Exception {
        JsonNode content = objectMapper.readTree(json).get("content");
        String lowerKw = kw.toLowerCase(Locale.ROOT);
        long prevId = Long.MIN_VALUE;
        for (JsonNode item : content) {
            long id = item.get("id").asLong();
            assertTrue(id > prevId, "Danh sách phải sắp tăng dần theo id");
            prevId = id;
            if (expectedGenre != null) {
                assertEquals(expectedGenre, item.get("genre").asText());
            }
            String title = item.get("title").asText().toLowerCase(Locale.ROOT);
            String author = item.get("author").asText().toLowerCase(Locale.ROOT);
            assertTrue(title.contains(lowerKw) || author.contains(lowerKw));
        }
    }
}
