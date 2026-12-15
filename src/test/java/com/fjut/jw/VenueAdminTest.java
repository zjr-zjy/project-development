package com.fjut.jw;

import com.fjut.jw.course.internal.model.Venue;
import com.fjut.jw.course.internal.repository.VenueRepository;
import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.Role;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * C-08 场地管理自测:V7002 种子 638 间逐栋核对与抽查(GJ01-302 普通 60/GJ01-108 阶梯 150/BS01-101 实验室 40)、
 * 组合筛选分页(campus/building/floor/venueType/minCapacity/status)、新增(重复 9000/楼栋清单外 9000/
 * 楼层房间序超限 9000/格式非法 9000)、编辑与编号不可改、状态可用停用、物理删除后查询 9000、学生越权 403。
 * 测试只触碰 4 个种子房间并在每个用例前后双向还原种子值,保证幂等可重跑。
 */
@SpringBootTest
@AutoConfigureMockMvc
class VenueAdminTest {

    /** 测试触碰的种子房间:venueId/buildingCode/campus/buildingType/floor/roomSeq/venueType/capacity */
    private static final List<String[]> TOUCHED_SEED = List.of(
            new String[]{"GJ01-302", "GJ01", "G", "J", "3", "2", "TEACH", "60"},
            new String[]{"GJ01-505", "GJ01", "G", "J", "5", "5", "TEACH", "60"},
            new String[]{"BJ01-101", "BJ01", "B", "J", "1", "1", "TEACH", "60"},
            new String[]{"NS01-206", "NS01", "N", "S", "2", "6", "LAB", "40"});

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private VenueRepository venueRepository;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final List<String> createdUsernames = new ArrayList<>();

    private MockHttpSession adminSession;

    @BeforeEach
    void setUp() throws Exception {
        restoreSeeds();
        createdUsernames.clear();
        createAccount("admin_c08", "12345678a", Role.ADMIN);
        adminSession = login("admin_c08", "12345678a");
    }

    @AfterEach
    void cleanup() {
        restoreSeeds();
        createdUsernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        accountRepository.findByUsername("admin_c08").ifPresent(accountRepository::delete);
    }

    /** 还原被触碰的种子房间为 V7002 种子值(先删后插),清理上次运行残留 */
    private void restoreSeeds() {
        for (String[] seed : TOUCHED_SEED) {
            venueRepository.findById(seed[0]).ifPresent(venueRepository::delete);
            Venue venue = new Venue();
            venue.setVenueId(seed[0]);
            venue.setVenueName(seed[0]);
            venue.setBuildingCode(seed[1]);
            venue.setCampus(seed[2]);
            venue.setBuildingType(seed[3]);
            venue.setFloor(Integer.valueOf(seed[4]));
            venue.setRoomSeq(Integer.valueOf(seed[5]));
            venue.setVenueType(seed[6]);
            venue.setCapacity(Integer.valueOf(seed[7]));
            venue.setStatus("可用");
            venueRepository.save(venue);
        }
    }

    /**
     * 种子总量与逐栋核对:16 栋 638 间;教学楼 55 层 x 8 间 = 440(TEACH),实验楼 33 层 x 6 间 = 198(LAB);
     * 容量分布阶梯 150 x 10 间(每栋第 1 层 08 室)、普通 60 x 430 间、实验室 40 x 198 间。
     */
    @Test
    void seedTotal_638_andPerBuildingCounts() {
        Map<String, Long> byBuilding = venueRepository.findAll().stream()
                .collect(Collectors.groupingBy(Venue::getBuildingCode, Collectors.counting()));
        assertThat(byBuilding).hasSize(16)
                .containsEntry("GJ01", 40L).containsEntry("GS01", 30L)
                .containsEntry("BJ01", 48L).containsEntry("BJ02", 48L).containsEntry("BJ03", 48L)
                .containsEntry("BJ04", 48L).containsEntry("BJ05", 48L)
                .containsEntry("BS01", 36L).containsEntry("BS02", 36L).containsEntry("BS03", 36L)
                .containsEntry("NJ01", 40L).containsEntry("NJ02", 40L).containsEntry("NJ03", 40L)
                .containsEntry("NJ04", 40L)
                .containsEntry("NS01", 30L).containsEntry("NS02", 30L);
        assertThat(venueRepository.count()).isEqualTo(638);

        List<Venue> all = venueRepository.findAll();
        assertThat(all.stream().filter(v -> "TEACH".equals(v.getVenueType())).count()).isEqualTo(440);
        assertThat(all.stream().filter(v -> "LAB".equals(v.getVenueType())).count()).isEqualTo(198);
        assertThat(all.stream().filter(v -> v.getCapacity() == 150).count()).isEqualTo(10);
        assertThat(all.stream().filter(v -> v.getCapacity() == 60).count()).isEqualTo(430);
        assertThat(all.stream().filter(v -> v.getCapacity() == 40).count()).isEqualTo(198);
        assertThat(all.stream().filter(v -> "J".equals(v.getBuildingType()))
                .allMatch(v -> "TEACH".equals(v.getVenueType()))).isTrue();
        assertThat(all.stream().filter(v -> "S".equals(v.getBuildingType()))
                .allMatch(v -> "LAB".equals(v.getVenueType()))).isTrue();
        assertThat(all).allMatch(v -> v.getVenueName().equals(v.getVenueId()))
                .allMatch(v -> "可用".equals(v.getStatus()));
    }

    /** 抽查种子默认值:普通 60/阶梯 150(每栋第 1 层 08 室)/实验室 40,名称=编号,推导字段一致 */
    @Test
    void detail_spotChecks_seedDefaults() throws Exception {
        mockMvc.perform(get("/api/venues/GJ01-302").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.venueId").value("GJ01-302"))
                .andExpect(jsonPath("$.data.venueName").value("GJ01-302"))
                .andExpect(jsonPath("$.data.campus").value("G"))
                .andExpect(jsonPath("$.data.buildingCode").value("GJ01"))
                .andExpect(jsonPath("$.data.buildingType").value("J"))
                .andExpect(jsonPath("$.data.floor").value(3))
                .andExpect(jsonPath("$.data.roomSeq").value(2))
                .andExpect(jsonPath("$.data.venueType").value("TEACH"))
                .andExpect(jsonPath("$.data.capacity").value(60))
                .andExpect(jsonPath("$.data.status").value("可用"));

        mockMvc.perform(get("/api/venues/GJ01-108").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.floor").value(1))
                .andExpect(jsonPath("$.data.roomSeq").value(8))
                .andExpect(jsonPath("$.data.capacity").value(150));

        mockMvc.perform(get("/api/venues/BS01-101").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.campus").value("B"))
                .andExpect(jsonPath("$.data.buildingType").value("S"))
                .andExpect(jsonPath("$.data.venueType").value("LAB"))
                .andExpect(jsonPath("$.data.capacity").value(40));
    }

    /** 组合筛选与分页:校区/楼栋+楼层/类型/容量下限/状态,page 从 1 起、size 上限 100 */
    @Test
    void list_filtersAndPagination() throws Exception {
        mockMvc.perform(get("/api/venues").session(adminSession).param("campus", "G"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(70));   // GJ01 40 + GS01 30

        mockMvc.perform(get("/api/venues").session(adminSession)
                        .param("campus", "N").param("venueType", "LAB"))
                .andExpect(jsonPath("$.data.total").value(60));   // NS01 30 + NS02 30

        mockMvc.perform(get("/api/venues").session(adminSession)
                        .param("building", "GJ01").param("floor", "3"))
                .andExpect(jsonPath("$.data.total").value(8))
                .andExpect(jsonPath("$.data.items[0].buildingCode").value("GJ01"))
                .andExpect(jsonPath("$.data.items[0].floor").value(3));

        mockMvc.perform(get("/api/venues").session(adminSession).param("venueType", "LAB"))
                .andExpect(jsonPath("$.data.total").value(198));

        mockMvc.perform(get("/api/venues").session(adminSession).param("minCapacity", "150"))
                .andExpect(jsonPath("$.data.total").value(10));

        mockMvc.perform(get("/api/venues").session(adminSession)
                        .param("status", "可用").param("page", "2").param("size", "100"))
                .andExpect(jsonPath("$.data.total").value(638))
                .andExpect(jsonPath("$.data.page").value(2))
                .andExpect(jsonPath("$.data.items.length()").value(100))
                .andExpect(jsonPath("$.data.items[0].status").value("可用"));

        mockMvc.perform(get("/api/venues").session(adminSession).param("status", "停用"))
                .andExpect(jsonPath("$.data.total").value(0));
    }

    /** 新增边界:编号重复 9000、楼栋清单外 9000、楼层超限 9000、房间序超限 9000、格式非法 9000 */
    @Test
    void create_rejectsDuplicateAndInvalidVenueId_9000() throws Exception {
        mockMvc.perform(post("/api/venues").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueId\":\"GJ01-302\",\"capacity\":60}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(9000));

        mockMvc.perform(post("/api/venues").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueId\":\"GJ09-101\",\"capacity\":60}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(9000));

        mockMvc.perform(post("/api/venues").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueId\":\"GJ01-601\",\"capacity\":60}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(9000));

        mockMvc.perform(post("/api/venues").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueId\":\"GJ01-109\",\"capacity\":60}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(9000));

        mockMvc.perform(post("/api/venues").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueId\":\"GJ1-101\",\"capacity\":60}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(9000));
    }

    /** 新增-编辑-状态-删除全流程:删除种子腾编号后新增,推导字段正确,编号不可改(不在请求中),容量越界 9000 */
    @Test
    void venue_crudFlow_andStatusChange() throws Exception {
        // 删除种子房间腾出编号(顺带覆盖物理删除)
        mockMvc.perform(delete("/api/venues/GJ01-505").session(adminSession).with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        // 新增:名称缺省可省,推导字段由编号产生
        mockMvc.perform(post("/api/venues").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueId\":\"GJ01-505\",\"venueName\":\"GJ01-505 报告厅\",\"capacity\":80}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").value("GJ01-505"));

        mockMvc.perform(get("/api/venues/GJ01-505").session(adminSession))
                .andExpect(jsonPath("$.data.venueName").value("GJ01-505 报告厅"))
                .andExpect(jsonPath("$.data.venueType").value("TEACH"))
                .andExpect(jsonPath("$.data.capacity").value(80))
                .andExpect(jsonPath("$.data.status").value("可用"));

        // 编辑名称与容量
        mockMvc.perform(put("/api/venues/GJ01-505").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueName\":\"GJ01-505 多媒体教室\",\"capacity\":75}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        // 容量越界 9000(@Max(999)/@Positive)
        mockMvc.perform(put("/api/venues/GJ01-505").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"venueName\":\"GJ01-505 多媒体教室\",\"capacity\":1000}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(9000));

        mockMvc.perform(get("/api/venues/GJ01-505").session(adminSession))
                .andExpect(jsonPath("$.data.venueName").value("GJ01-505 多媒体教室"))
                .andExpect(jsonPath("$.data.capacity").value(75));

        // 停用后可按状态筛出
        mockMvc.perform(patch("/api/venues/GJ01-505/status").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"停用\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(get("/api/venues").session(adminSession)
                        .param("building", "GJ01").param("status", "停用"))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].venueId").value("GJ01-505"));

        // 非法状态 9000
        mockMvc.perform(patch("/api/venues/GJ01-505/status").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"启用\"}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(9000));

        // 物理删除后查询 9000
        mockMvc.perform(delete("/api/venues/GJ01-505").session(adminSession).with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(get("/api/venues/GJ01-505").session(adminSession))
                .andExpect(jsonPath("$.code").value(9000));
    }

    /** 学生越权:场地管理全部仅管理员,查询与变更均 403 */
    @Test
    void studentRole_forbiddenOnVenueAdmin() throws Exception {
        createAccount("stu_c08", "12345678a", Role.STUDENT);
        MockHttpSession session = login("stu_c08", "12345678a");

        mockMvc.perform(get("/api/venues").session(session).param("page", "1").param("size", "10"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));

        mockMvc.perform(delete("/api/venues/GJ01-302").session(session).with(csrf().asHeader()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));
    }

    private void createAccount(String username, String password, Role role) {
        UserAccount account = new UserAccount();
        account.setUsername(username);
        account.setPasswordHash(passwordEncoder.encode(password));
        account.setRole(role);
        account.setStatus(1);
        accountRepository.save(account);
        createdUsernames.add(username);
    }

    private MockHttpSession login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }
}
