package com.sky.controller.admin;

import com.sky.constant.JwtClaimsConstant;
import com.sky.dto.EmployeeDTO;
import com.sky.dto.EmployeeLoginDTO;
import com.sky.dto.EmployeePageQueryDTO;
import com.sky.entity.Employee;
import com.sky.properties.JwtProperties;
import com.sky.result.PageResult;
import com.sky.result.Result;
import com.sky.security.RequirePermission;
import com.sky.entity.Store;
import com.sky.service.EmployeeService;
import com.sky.service.PermissionService;
import com.sky.service.StoreService;
import com.sky.entity.RoleDefinition;
import com.sky.utils.JwtUtil;
import com.sky.vo.EmployeeLoginVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

/**
 * 员工管理
 */
@RestController
@RequestMapping("/admin/employee")
@Slf4j
public class EmployeeController {

    @Autowired
    private EmployeeService employeeService;
    @Autowired
    private JwtProperties jwtProperties;
    @Autowired
    private StoreService storeService;
    @Autowired
    private PermissionService permissionService;

    /**
     * 登录
     *
     * @param employeeLoginDTO
     * @return
     */
    @PostMapping("/login")
    public Result<EmployeeLoginVO> login(@RequestBody EmployeeLoginDTO employeeLoginDTO) {
        log.info("员工登录：{}", employeeLoginDTO);

        Employee employee = employeeService.login(employeeLoginDTO);

        String roleCode = employee.getRoleCode() == null ? "STORE_STAFF" : employee.getRoleCode();
        RoleDefinition role = permissionService.role(roleCode);
        if (role == null) {
            role = new RoleDefinition();
            role.setCode(roleCode);
            role.setDataScope("STORE");
        }

        //登录成功后，生成jwt令牌
        Map<String, Object> claims = new HashMap<>();
        claims.put(JwtClaimsConstant.EMP_ID, employee.getId());
        claims.put(JwtClaimsConstant.MERCHANT_ID, employee.getMerchantId());
        // 平台账号不绑定门店，claim 缺省比塞 null 更安全
        if (employee.getStoreId() != null) {
            claims.put(JwtClaimsConstant.STORE_ID, employee.getStoreId());
        }
        claims.put(JwtClaimsConstant.ROLE, roleCode);
        claims.put(JwtClaimsConstant.DATA_SCOPE, role.getDataScope());
        claims.put(JwtClaimsConstant.TOKEN_VERSION, employee.getTokenVersion() == null ? 0 : employee.getTokenVersion());
        String token = JwtUtil.createJWT(
                jwtProperties.getAdminSecretKey(),
                jwtProperties.getAdminTtl(),
                claims);

        Store store = employee.getStoreId() == null ? null : storeService.getById(employee.getStoreId());
        EmployeeLoginVO employeeLoginVO = EmployeeLoginVO.builder()
                .id(employee.getId())
                .userName(employee.getUsername())
                .name(employee.getName())
                .merchantId(employee.getMerchantId())
                .storeId(employee.getStoreId())
                .storeName(store == null ? null : store.getName())
                .roleCode(roleCode)
                .dataScope(role.getDataScope())
                .permissions(permissionService.permissions(roleCode))
                .token(token)
                .homePath("PLATFORM_ADMIN".equals(roleCode) ? "/platform/" : "/#/dashboard")
                .build();

        return Result.success(employeeLoginVO);
    }

    /**
     * 退出
     *
     * @return
     */
    @PostMapping("/logout")
    public Result<String> logout() {
        return Result.success();
    }

    @RequirePermission("employee:write")
    @PostMapping
    public Result save(@RequestBody EmployeeDTO employeeDTO) {
        log.info("新增员工，员工信息：{}", employeeDTO);
        employeeService.save(employeeDTO);
        return Result.success();
    }

    @RequirePermission("employee:read")
    @GetMapping("/page")
    public Result page(EmployeePageQueryDTO employeePageQueryDTO) {
        log.info("员工信息分页查询:{}",employeePageQueryDTO);
        PageResult pageResult = employeeService.page(employeePageQueryDTO);
        return Result.success(pageResult);
    }

    @RequirePermission("employee:write")
    @PostMapping("/status/{status}")
    public Result startOrStop(@PathVariable Integer status, Long id) {
        log.info("员工账号启用禁用：{}", id);
        employeeService.startOrStop(status, id);
        return Result.success();
    }

    @RequirePermission("employee:read")
    @GetMapping("/{id}")
    public Result<Employee> getById(@PathVariable Long id) {
        log.info("查询员工信息：{}", id);
        Employee employee = employeeService.getById(id);
        return Result.success(employee);
    }

    @RequirePermission("employee:write")
    @PutMapping
    public Result update(@RequestBody EmployeeDTO employeeDTO) {
        log.info("员工信息修改：{}", employeeDTO);
        employeeService.update(employeeDTO);
        return Result.success();
    }
}
