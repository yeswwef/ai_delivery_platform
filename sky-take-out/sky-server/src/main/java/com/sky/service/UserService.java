package com.sky.service;

import com.sky.dto.UserLoginDTO;
import com.sky.dto.UserPasswordChangeDTO;
import com.sky.dto.UserPasswordLoginDTO;
import com.sky.dto.UserProfileDTO;
import com.sky.dto.UserRegisterDTO;
import com.sky.entity.User;
import com.sky.vo.UserProfileVO;

public interface UserService {
    User wxLogin(UserLoginDTO userLoginDTO);

    User register(UserRegisterDTO userRegisterDTO);

    User loginByPassword(UserPasswordLoginDTO loginDTO);

    UserProfileVO getProfile(Long userId);

    UserProfileVO updateProfile(Long userId, UserProfileDTO profileDTO);

    void changePassword(Long userId, UserPasswordChangeDTO dto);

    String uploadAvatar(Long userId, org.springframework.web.multipart.MultipartFile file);
}
