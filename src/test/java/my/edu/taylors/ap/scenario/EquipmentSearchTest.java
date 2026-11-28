// AI-ASSISTED: ChatGPT, 2026-11-28
package my.edu.taylors.ap.scenario;

import my.edu.taylors.ap.config.GroupSeeder;
import my.edu.taylors.ap.data.JsonStore;
import my.edu.taylors.ap.scenario.makerspace.*;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.Clock;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EquipmentSearchTest {
    static final String QUILLMARK = "generated";

    private MakerspaceService service() throws Exception {
        List<Equipment> equipment = JsonStore.of(
                Path.of("scenarios/s2-makerspace/data/equipment.json"), Equipment.class).findAll();
        return new MakerspaceService(equipment, List.of(),
                MakerspaceRules.from(GroupSeeder.profileFor(22)), Clock.systemDefaultZone());
    }

    @Test void searchAndReset() throws Exception {
        MakerspaceService service = service();
        assertEquals(12, service.equipmentStock("", List.of()).size());
        assertEquals(12, service.find(null).size());
        assertEquals(2, service.find(" PRINTER3D ").size());
        assertEquals(2, service.equipmentStock("printer", List.of()).size());
        assertEquals(2, service.equipmentStock(" PRINTER3D ", List.of()).size());
        assertEquals(1, service.equipmentStock("eq-ele-01", List.of()).size());
        assertTrue(service.equipmentStock("not-a-real-item", List.of()).isEmpty());
        assertEquals(12, service.equipmentStock("", List.of()).size());
    }

    @Test void categoriesAndTool() throws Exception {
        MakerspaceService service = service();
        assertEquals(List.of("ELECTRONICS", "LASER", "PRINTER3D", "SOLDERING", "TOOL"),
                service.equipmentCategories());
        MakerspaceTools tools = new MakerspaceTools(service,
                JsonStore.of(Path.of("scenarios/s2-makerspace/data/loans.json"), Loan.class), Clock.systemDefaultZone());
        assertEquals("Equipment categories: ELECTRONICS, LASER, PRINTER3D, SOLDERING, TOOL",
                tools.listEquipmentCategories());
    }

    @Test void availableStockExcludesActiveLoans() throws Exception {
        MakerspaceService service = service();
        Loan active = new Loan("TEST-1", "MKR-0113", "EQ-ELE-01", "2026-11-26T10:00", "2026-11-27T10:00", null);
        Loan returned = active.returned("2026-11-26T11:00");
        var row = service.equipmentStock("EQ-ELE-01", List.of(active, returned)).getFirst();
        assertEquals(10, row.equipment().quantity());
        assertEquals(9, row.available());
    }
}
