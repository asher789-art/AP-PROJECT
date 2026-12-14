package my.edu.taylors.ap.scenario.mine;

import java.util.List;

// Connects LoanService to JsonStore<Loan> in MyScenarioModule (or an in-memory list in tests)
public interface LoanRepository {
    List<Loan> loadAll();
    void saveAll(List<Loan> loans);
}
