package vn.rikkei.libra;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.util.Set;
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
class ReaderLoansTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private BookRepository bookRepository;

    @Autowired
    private LoanRepository loanRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void layLichSuMuonVaCacCaBienTinhTrangPhiTreHan() throws Exception {
        Book book = bookRepository.findAll().stream().findFirst().orElseThrow();
        LocalDate today = LocalDate.now();
        String email = "edge.case.user@example.com";

        // 1. Trả muộn 3 ngày: RETURNED, overdueDays = 3, lateFee = 15000
        Loan returnedLate = new Loan();
        returnedLate.setBook(book);
        returnedLate.setReaderEmail(email);
        returnedLate.setBorrowedAt(today.minusDays(20));
        returnedLate.setDueDate(today.minusDays(6));
        returnedLate.setReturnedAt(today.minusDays(3));
        returnedLate.setRenewCount(0);
        returnedLate = loanRepository.save(returnedLate);

        // 2. Quá hạn chưa trả 4 ngày: OVERDUE, overdueDays = 4, lateFee = 20000
        Loan overdue = new Loan();
        overdue.setBook(book);
        overdue.setReaderEmail(email);
        overdue.setBorrowedAt(today.minusDays(18));
        overdue.setDueDate(today.minusDays(4));
        overdue.setRenewCount(1);
        overdue = loanRepository.save(overdue);

        // 3. Trả sớm (cùng dueDate với ca hạn hôm nay để kiểm tra sắp xếp theo id): RETURNED, overdueDays = 0, lateFee = 0
        Loan returnedEarly = new Loan();
        returnedEarly.setBook(book);
        returnedEarly.setReaderEmail(email);
        returnedEarly.setBorrowedAt(today.minusDays(14));
        returnedEarly.setDueDate(today);
        returnedEarly.setReturnedAt(today.minusDays(2));
        returnedEarly.setRenewCount(0);
        returnedEarly = loanRepository.save(returnedEarly);

        // 4. Hạn đúng hôm nay chưa trả: ACTIVE, overdueDays = 0, lateFee = 0
        Loan dueToday = new Loan();
        dueToday.setBook(book);
        dueToday.setReaderEmail(email);
        dueToday.setBorrowedAt(today.minusDays(14));
        dueToday.setDueDate(today);
        dueToday.setRenewCount(0);
        dueToday = loanRepository.save(dueToday);

        // Gọi không lọc status -> kiểm tra thứ tự dueDate asc, id asc và đủ 10 trường
        String allJson = mvc.perform(get("/api/readers/{email}/loans", email))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$[0].id").value(returnedLate.getId()))
                .andExpect(jsonPath("$[0].status").value("RETURNED"))
                .andExpect(jsonPath("$[0].overdueDays").value(3))
                .andExpect(jsonPath("$[0].lateFee").value(15000))
                .andExpect(jsonPath("$[1].id").value(overdue.getId()))
                .andExpect(jsonPath("$[1].status").value("OVERDUE"))
                .andExpect(jsonPath("$[1].overdueDays").value(4))
                .andExpect(jsonPath("$[1].lateFee").value(20000))
                .andExpect(jsonPath("$[2].id").value(returnedEarly.getId()))
                .andExpect(jsonPath("$[2].status").value("RETURNED"))
                .andExpect(jsonPath("$[2].overdueDays").value(0))
                .andExpect(jsonPath("$[2].lateFee").value(0))
                .andExpect(jsonPath("$[3].id").value(dueToday.getId()))
                .andExpect(jsonPath("$[3].status").value("ACTIVE"))
                .andExpect(jsonPath("$[3].overdueDays").value(0))
                .andExpect(jsonPath("$[3].lateFee").value(0))
                .andReturn().getResponse().getContentAsString();

        JsonNode arr = objectMapper.readTree(allJson);
        Set<String> expectedFields = Set.of(
                "id", "bookId", "bookTitle", "borrowedAt", "dueDate",
                "returnedAt", "renewCount", "status", "overdueDays", "lateFee");
        assertEquals(expectedFields.size(), arr.get(0).size());
        expectedFields.forEach(f -> assertEquals(true, arr.get(0).has(f), "Thiếu trường " + f));

        // Lọc status viết thường
        mvc.perform(get("/api/readers/{email}/loans", email).param("status", "active"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(dueToday.getId()));

        mvc.perform(get("/api/readers/{email}/loans", email).param("status", "overdue"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(overdue.getId()));

        mvc.perform(get("/api/readers/{email}/loans", email).param("status", "returned"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));

        // status sai -> 400 BAD_REQUEST
        mvc.perform(get("/api/readers/{email}/loans", email).param("status", "UNKNOWN"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
    }

    @Test
    void emailCoDauChamKhongBiCatVaChuaMuonTraMangRong() throws Exception {
        // Email có dấu chấm an.nguyen@example.com
        mvc.perform(get("/api/readers/an.nguyen@example.com/loans"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());

        // Chưa mượn lần nào -> 200 và []
        mvc.perform(get("/api/readers/chua.muon.bao.gio@example.com/loans"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }
}
