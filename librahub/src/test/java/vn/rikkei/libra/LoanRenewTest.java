package vn.rikkei.libra;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import vn.rikkei.libra.book.Book;
import vn.rikkei.libra.book.BookRepository;
import vn.rikkei.libra.loan.Loan;
import vn.rikkei.libra.loan.LoanRepository;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class LoanRenewTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private BookRepository bookRepository;

    @Autowired
    private LoanRepository loanRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void giaHanThanhCongVaToiDa2LanKeCaDueDateHomNay() throws Exception {
        Book book = bookRepository.findAll().stream().findFirst().orElseThrow();
        LocalDate today = LocalDate.now();

        Loan loan = new Loan();
        loan.setBook(book);
        loan.setReaderEmail("renew.ok@example.com");
        loan.setBorrowedAt(today.minusDays(14));
        loan.setDueDate(today);
        loan.setRenewCount(0);
        loan = loanRepository.save(loan);

        // Lần 1: dueDate đúng hôm nay vẫn được gia hạn
        String res1 = mvc.perform(post("/api/loans/{id}/renew", loan.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(loan.getId()))
                .andExpect(jsonPath("$.bookId").value(book.getId()))
                .andExpect(jsonPath("$.bookTitle").value(book.getTitle()))
                .andExpect(jsonPath("$.readerEmail").value("renew.ok@example.com"))
                .andExpect(jsonPath("$.renewCount").value(1))
                .andReturn().getResponse().getContentAsString();
        JsonNode json1 = objectMapper.readTree(res1);
        assertEquals(today.plusDays(7), LocalDate.parse(json1.get("dueDate").asText()));

        // Lần 2: gia hạn tiếp
        String res2 = mvc.perform(post("/api/loans/{id}/renew", loan.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.renewCount").value(2))
                .andReturn().getResponse().getContentAsString();
        JsonNode json2 = objectMapper.readTree(res2);
        assertEquals(today.plusDays(14), LocalDate.parse(json2.get("dueDate").asText()));

        // Lần 3: renewCount đã là 2 -> 409 RENEW_LIMIT
        mvc.perform(post("/api/loans/{id}/renew", loan.getId()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("RENEW_LIMIT"));
    }

    @Test
    void giaHanThatBaiKhiKhongTonTaiDaTraHoacQuaHan() throws Exception {
        Book book = bookRepository.findAll().stream().findFirst().orElseThrow();
        LocalDate today = LocalDate.now();

        // 1. Không có lượt mượn -> 404 NOT_FOUND
        mvc.perform(post("/api/loans/{id}/renew", 999999L))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));

        // 2. Đã trả (kể cả dueDate quá hạn / renewCount=2) -> ưu tiên 409 ALREADY_RETURNED
        Loan returnedLoan = new Loan();
        returnedLoan.setBook(book);
        returnedLoan.setReaderEmail("returned@example.com");
        returnedLoan.setBorrowedAt(today.minusDays(20));
        returnedLoan.setDueDate(today.minusDays(6));
        returnedLoan.setReturnedAt(today.minusDays(1));
        returnedLoan.setRenewCount(2);
        returnedLoan = loanRepository.save(returnedLoan);

        mvc.perform(post("/api/loans/{id}/renew", returnedLoan.getId()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("ALREADY_RETURNED"));

        // 3. Chưa trả nhưng dueDate trước hôm nay -> 409 OVERDUE
        Loan overdueLoan = new Loan();
        overdueLoan.setBook(book);
        overdueLoan.setReaderEmail("overdue@example.com");
        overdueLoan.setBorrowedAt(today.minusDays(15));
        overdueLoan.setDueDate(today.minusDays(1));
        overdueLoan.setRenewCount(2);
        overdueLoan = loanRepository.save(overdueLoan);

        mvc.perform(post("/api/loans/{id}/renew", overdueLoan.getId()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("OVERDUE"));
    }
}
