package com.sky.service.impl;


import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.sky.constant.MessageConstant;
import com.sky.dto.UserLoginDTO;
import com.sky.dto.UserPasswordChangeDTO;
import com.sky.dto.UserPasswordLoginDTO;
import com.sky.dto.UserProfileDTO;
import com.sky.dto.UserRegisterDTO;
import com.sky.exception.AccountAlreadyExistException;
import com.sky.exception.BaseException;
import com.sky.entity.Orders;
import com.sky.entity.User;
import com.sky.exception.LoginFailedException;
import com.sky.mapper.UserMapper;
import com.sky.properties.WeChatProperties;
import com.sky.service.UserService;
import com.sky.service.CaptchaService;
import com.sky.utils.HttpClientUtil;
import com.sky.vo.UserProfileVO;
import com.sky.vo.UserReportVO;
import org.apache.commons.lang.StringUtils;
import org.apache.logging.log4j.message.Message;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class UserServiceImpl implements UserService {
    // 微信服务接口地址
    public static final String WX_LOGIN = "https://api.weixin.qq.com/sns/jscode2session";

    @Autowired
    private WeChatProperties weChatProperties;
    @Autowired
    private UserMapper userMapper;

    @Autowired
    private CaptchaService captchaService;

    @Value("${sky.upload.dir:D:/ai_delivery_platform/upload}")
    private String uploadDir;

    @Override
    public User wxLogin(UserLoginDTO userLoginDTO) {
        // 调用微信接口服务，获得当前微信用户的openid
        Map<String, String> map = new HashMap<>();
        map.put("appid",weChatProperties.getAppid());
        map.put("secret",weChatProperties.getSecret());
        map.put("js_code",userLoginDTO.getCode());
        map.put("grant_type","authorization_code");

        String json = HttpClientUtil.doGet(WX_LOGIN, map);

        JSONObject jsonObject = JSON.parseObject(json);
        String openid = jsonObject.getString("openid");
        //判断openid是否为空
        // 正确：openid为空才抛异常（微信接口失败）
        if (openid == null || openid.isEmpty()) {
            throw new LoginFailedException(MessageConstant.LOGIN_FAILED);
        }
        //根据openid查询数据库，判断当前微信用户是否为新用户
        User user = userMapper.getByOpenid(openid);

        //插入数据库
        if (user == null){
            user = User.builder()
                    .openid(openid)
                    .createTime(LocalDateTime.now())
                    .build();
            userMapper.insert(user);
        }
        return user;
    }

    @Override
    public User register(UserRegisterDTO dto) {
        if (dto == null || isBlank(dto.getUsername()) || isBlank(dto.getPassword())) {
            throw new LoginFailedException("账号和密码不能为空");
        }
        String username = dto.getUsername().trim();
        if (username.length() < 3 || username.length() > 30) {
            throw new LoginFailedException("账号长度需为 3-30 位");
        }
        if (dto.getPassword().length() < 3) {
            throw new LoginFailedException("密码至少 3 位");
        }
        if (userMapper.getByUsername(username) != null) {
            throw new AccountAlreadyExistException("账号已存在");
        }
        User user = User.builder()
                .username(username)
                .password(sha256(dto.getPassword()))
                .name(isBlank(dto.getNickName()) ? username : dto.getNickName().trim())
                .createTime(LocalDateTime.now())
                .build();
        userMapper.insert(user);
        return user;
    }

    @Override
    public User loginByPassword(UserPasswordLoginDTO dto) {
        if (dto == null || isBlank(dto.getUsername()) || isBlank(dto.getPassword())) {
            throw new LoginFailedException("账号和密码不能为空");
        }
        if (!isBlank(dto.getCaptchaKey()) && !captchaService.verify(dto.getCaptchaKey(), dto.getCaptchaCode())) {
            throw new LoginFailedException("验证码错误或已过期");
        }
        User user = userMapper.getByUsername(dto.getUsername().trim());
        if (user == null || !sha256(dto.getPassword()).equals(user.getPassword())) {
            throw new LoginFailedException("账号或密码错误");
        }
        return user;
    }

    @Override
    public UserProfileVO getProfile(Long userId) {
        User user = userMapper.getById(userId);
        if (user == null) {
            throw new LoginFailedException("用户不存在，请重新登录");
        }
        return UserProfileVO.builder()
                .id(user.getId())
                .username(user.getUsername())
                .name(user.getName())
                .phone(user.getPhone())
                .avatar(user.getAvatar())
                .build();
    }

    @Override
    public UserProfileVO updateProfile(Long userId, UserProfileDTO profileDTO) {
        User user = userMapper.getById(userId);
        if (user == null) {
            throw new LoginFailedException("用户不存在，请重新登录");
        }
        if (profileDTO == null) {
            throw new LoginFailedException("资料不能为空");
        }
        String name = profileDTO.getName() == null ? "" : profileDTO.getName().trim();
        if (isBlank(name)) {
            throw new LoginFailedException("昵称不能为空");
        }
        if (name.length() > 32) {
            throw new LoginFailedException("昵称不能超过 32 个字符");
        }
        String phone = profileDTO.getPhone() == null ? "" : profileDTO.getPhone().trim();
        if (!phone.isEmpty() && !phone.matches("1[3-9]\\d{9}")) {
            throw new LoginFailedException("手机号格式不正确");
        }
        user.setName(name);
        if (!phone.isEmpty()) {
            user.setPhone(phone);
        }
        if (profileDTO.getAvatar() != null && !profileDTO.getAvatar().trim().isEmpty()) {
            user.setAvatar(profileDTO.getAvatar().trim());
        }
        userMapper.updateProfile(user);
        return UserProfileVO.builder()
                .id(user.getId())
                .username(user.getUsername())
                .name(user.getName())
                .phone(user.getPhone())
                .avatar(user.getAvatar())
                .build();
    }

    @Override
    public void changePassword(Long userId, UserPasswordChangeDTO dto) {
        if (dto == null || isBlank(dto.getOldPassword()) || isBlank(dto.getNewPassword())) {
            throw new LoginFailedException("原密码和新密码不能为空");
        }
        if (dto.getNewPassword().length() < 6) {
            throw new LoginFailedException("新密码至少 6 位");
        }
        User user = userMapper.getById(userId);
        if (user == null) {
            throw new LoginFailedException("用户不存在，请重新登录");
        }
        if (!sha256(dto.getOldPassword()).equals(user.getPassword())) {
            throw new LoginFailedException("原密码不正确");
        }
        if (dto.getOldPassword().equals(dto.getNewPassword())) {
            throw new LoginFailedException("新密码不能与原密码相同");
        }
        userMapper.updatePassword(userId, sha256(dto.getNewPassword()));
    }

    @Override
    public String uploadAvatar(Long userId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BaseException("请选择头像文件");
        }
        if (file.getSize() > 2 * 1024 * 1024) {
            throw new BaseException("头像不能超过 2MB");
        }
        String original = file.getOriginalFilename() == null ? "avatar.png" : file.getOriginalFilename();
        String ext = original.contains(".") ? original.substring(original.lastIndexOf('.') + 1).toLowerCase() : "png";
        if (!ext.equals("png") && !ext.equals("jpg") && !ext.equals("jpeg") && !ext.equals("webp")) {
            throw new BaseException("只支持 png/jpg/webp 图片");
        }
        try {
            Path dir = Paths.get(uploadDir, "avatar");
            Files.createDirectories(dir);
            String name = userId + "_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12) + "." + ext;
            file.transferTo(dir.resolve(name).toFile());
            String url = "/upload/avatar/" + name;
            userMapper.updateAvatar(userId, url);
            return url;
        } catch (Exception e) {
            throw new BaseException("头像上传失败");
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private String sha256(String value) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("密码加密失败", e);
        }
    }
}
