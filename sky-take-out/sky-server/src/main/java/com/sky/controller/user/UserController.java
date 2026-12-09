package com.sky.controller.user;

import com.sky.constant.JwtClaimsConstant;
import com.sky.context.BaseContext;
import com.sky.dto.UserLoginDTO;
import com.sky.dto.UserPasswordChangeDTO;
import com.sky.dto.UserPasswordLoginDTO;
import com.sky.dto.UserProfileDTO;
import com.sky.dto.UserRegisterDTO;
import com.sky.entity.User;
import com.sky.properties.JwtProperties;
import com.sky.result.Result;
import com.sky.service.UserService;
import com.sky.utils.JwtUtil;
import com.sky.vo.UserLoginVO;
import com.sky.vo.UserProfileVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/user/user")
@Slf4j
public class UserController {

    @Autowired
    private UserService userService;

    @Autowired
    private JwtProperties jwtProperties;

    @PostMapping("/login")
    public Result<UserLoginVO> login(@RequestBody UserLoginDTO userLoginDTO) {
        User user = userService.wxLogin(userLoginDTO);
        return Result.success(toLoginVO(user));
    }

    @PostMapping("/register")
    public Result<UserLoginVO> register(@RequestBody UserRegisterDTO dto) {
        User user = userService.register(dto);
        return Result.success(toLoginVO(user));
    }

    @PostMapping("/login/password")
    public Result<UserLoginVO> loginByPassword(@RequestBody UserPasswordLoginDTO dto) {
        User user = userService.loginByPassword(dto);
        return Result.success(toLoginVO(user));
    }

    @GetMapping("/profile")
    public Result<UserProfileVO> getProfile() {
        return Result.success(userService.getProfile(BaseContext.getCurrentId()));
    }

    @PutMapping("/profile")
    public Result<UserProfileVO> updateProfile(@RequestBody UserProfileDTO dto) {
        return Result.success(userService.updateProfile(BaseContext.getCurrentId(), dto));
    }

    @PostMapping("/avatar")
    public Result<Map<String, Object>> uploadAvatar(@org.springframework.web.bind.annotation.RequestParam("file") MultipartFile file) {
        String url = userService.uploadAvatar(BaseContext.getCurrentId(), file);
        Map<String, Object> data = new HashMap<>();
        data.put("avatar", url);
        return Result.success(data);
    }

    @PutMapping("/password")
    public Result<String> changePassword(@RequestBody UserPasswordChangeDTO dto) {
        userService.changePassword(BaseContext.getCurrentId(), dto);
        return Result.success("密码修改成功");
    }

    private UserLoginVO toLoginVO(User user) {
        Map<String, Object> claims = new HashMap<>();
        claims.put(JwtClaimsConstant.USER_ID, user.getId());
        String jwt = JwtUtil.createJWT(jwtProperties.getUserSecretKey(), jwtProperties.getUserTtl(), claims);

        return UserLoginVO.builder()
                .id(user.getId())
                .openid(user.getOpenid())
                .username(user.getUsername())
                .name(user.getName())
                .phone(user.getPhone())
                .avatar(user.getAvatar())
                .token(jwt)
                .build();
    }
}
