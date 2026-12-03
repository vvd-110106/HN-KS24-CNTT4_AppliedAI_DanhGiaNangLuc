package vn.rikkei.libra;

import static org.hamcrest.Matchers.hasSize;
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
import vn.rikkei.libra.loan.Loan;
import vn.rikkei.libra.loan.LoanRepository;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class LoanFeatureTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private BookRepository bookRepository;

    @Autowired
    private LoanRepository loanRepository;

    @Autowired
    private ObjectMapper objectMapper;

    private Book anyAvailableBook() {
        return bookRepository.findByAvailableCopiesGreaterThanOrderByIdAsc(0)
                .stream()
                .findFirst()
                .orElseThrow();
    }

    private long borrowViaApi(long bookId, String email) throws Exception {
        String body = """
                {
                  "bookId": %d,
                  "readerEmail": "%s"
                }
                """.formatted(bookId, email);
        String res = mvc.perform(post("/api/loans")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(res).get("id").asLong();
    }

    @Test
    void giaHanThanhCongCong7NgayVaTangRenewCount() throws Exception {
        Book book = anyAvailableBook();
        long loanId = borrowViaApi(book.getId(), "feature.renew1@example.com");
        LocalDate initialDue = loanRepository.findById(loanId).orElseThrow().getDueDate();

        String res = mvc.perform(post("/api/loans/{id}/renew", loanId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(loanId))
                .andExpect(jsonPath("$.renewCount").value(1))
                .andReturn().getResponse().getContentAsString();

        JsonNode json = objectMapper.readTree(res);
        assertEquals(initialDue.plusDays(7), LocalDate.parse(json.get("dueDate").asText()));
    }

    @Test
    void giaHanLanThuBaTra409RenewLimit() throws Exception {
        Book book = anyAvailableBook();
        long loanId = borrowViaApi(book.getId(), "feature.renew3@example.com");

        mvc.perform(post("/api/loans/{id}/renew", loanId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.renewCount").value(1));

        mvc.perform(post("/api/loans/{id}/renew", loanId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.renewCount").value(2));

        mvc.perform(post("/api/loans/{id}/renew", loanId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("RENEW_LIMIT"));
    }

    @Test
    void giaHanQuaHanTra409OverdueVaDueDateHomNayVanGiaHanDuoc() throws Exception {
        Book book = anyAvailableBook();
        LocalDate today = LocalDate.now();

        Loan overdue = new Loan();
        overdue.setBook(book);
        overdue.setReaderEmail("feature.overdue@example.com");
        overdue.setBorrowedAt(today.minusDays(15));
        overdue.setDueDate(today.minusDays(1));
        overdue.setRenewCount(0);
        overdue = loanRepository.save(overdue);

        mvc.perform(post("/api/loans/{id}/renew", overdue.getId()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("OVERDUE"));

        Loan dueToday = new Loan();
        dueToday.setBook(book);
        dueToday.setReaderEmail("feature.duetoday@example.com");
        dueToday.setBorrowedAt(today.minusDays(14));
        dueToday.setDueDate(today);
        dueToday.setRenewCount(0);
        dueToday = loanRepository.save(dueToday);

        String res = mvc.perform(post("/api/loans/{id}/renew", dueToday.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.renewCount").value(1))
                .andReturn().getResponse().getContentAsString();
        assertEquals(today.plusDays(7), LocalDate.parse(objectMapper.readTree(res).get("dueDate").asText()));
    }

    @Test
    void giaHanLuotDaTraTra409AlreadyReturnedVaIdLaTra404() throws Exception {
        Book book = anyAvailableBook();
        long loanId = borrowViaApi(book.getId(), "feature.returned@example.com");

        mvc.perform(post("/api/loans/{id}/return", loanId))
                .andExpect(status().isOk());

        mvc.perform(post("/api/loans/{id}/renew", loanId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("ALREADY_RETURNED"));

        mvc.perform(post("/api/loans/{id}/renew", 9999999L))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    void danhSachLuotMuonDungThuTuDueDateStatusOverdueDaysVaLateFee() throws Exception {
        Book book = anyAvailableBook();
        LocalDate today = LocalDate.now();
        String email = "feature.history@example.com";

        // Quá hạn 5 ngày -> OVERDUE, overdueDays=5, lateFee=25000
        Loan overdue = new Loan();
        overdue.setBook(book);
        overdue.setReaderEmail(email);
        overdue.setBorrowedAt(today.minusDays(19));
        overdue.setDueDate(today.minusDays(5));
        overdue.setRenewCount(0);
        overdue = loanRepository.save(overdue);

        // Trả muộn 2 ngày -> RETURNED, overdueDays=2, lateFee=10000
        Loan returnedLate = new Loan();
        returnedLate.setBook(book);
        returnedLate.setReaderEmail(email);
        returnedLate.setBorrowedAt(today.minusDays(22));
        returnedLate.setDueDate(today.minusDays(8));
        returnedLate.setReturnedAt(today.minusDays(6));
        returnedLate.setRenewCount(0);
        returnedLate = loanRepository.save(returnedLate);

        // Trả sớm -> RETURNED, overdueDays=0, lateFee=0
        Loan returnedEarly = new Loan();
        returnedEarly.setBook(book);
        returnedEarly.setReaderEmail(email);
        returnedEarly.setBorrowedAt(today.minusDays(10));
        returnedEarly.setDueDate(today.plusDays(4));
        returnedEarly.setReturnedAt(today.minusDays(1));
        returnedEarly.setRenewCount(0);
        returnedEarly = loanRepository.save(returnedEarly);

        // Thứ tự dueDate tăng dần: today-8 (returnedLate), today-5 (overdue), today+4 (returnedEarly)
        mvc.perform(get("/api/readers/{email}/loans", email))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].id").value(returnedLate.getId()))
                .andExpect(jsonPath("$[0].status").value("RETURNED"))
                .andExpect(jsonPath("$[0].overdueDays").value(2))
                .andExpect(jsonPath("$[0].lateFee").value(10000))
                .andExpect(jsonPath("$[1].id").value(overdue.getId()))
                .andExpect(jsonPath("$[1].status").value("OVERDUE"))
                .andExpect(jsonPath("$[1].overdueDays").value(5))
                .andExpect(jsonPath("$[1].lateFee").value(25000))
                .andExpect(jsonPath("$[2].id").value(returnedEarly.getId()))
                .andExpect(jsonPath("$[2].status").value("RETURNED"))
                .andExpect(jsonPath("$[2].overdueDays").value(0))
                .andExpect(jsonPath("$[2].lateFee").value(0));
    }

    @Test
    void statusKhongHopLeTra400VaEmailChuaMuonTraMangRong() throws Exception {
        mvc.perform(get("/api/readers/{email}/loans", "feature.empty@example.com")
                        .param("status", "ABC"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        mvc.perform(get("/api/readers/{email}/loans", "feature.empty@example.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }
}
