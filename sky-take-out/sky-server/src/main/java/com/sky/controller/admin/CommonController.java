package com.sky.controller.admin;

import com.sky.result.Result;
import com.sky.utils.AliOssUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import javax.swing.plaf.multi.MultiFileChooserUI;
import java.io.IOException;
import java.util.UUID;
import com.sky.security.RequirePermission;

@RestController
@RequestMapping("/admin/common")
@Slf4j
public class CommonController {
    @Autowired
    private AliOssUtil aliOssUtil;
    @RequirePermission("file:upload")
    @RequestMapping("/upload")
    public Result<String> upload(MultipartFile  file){
        log.info("文件上传");
        try {
        //获取源文件名称

        String originalFilename = file.getOriginalFilename();
        //获取后缀

        String suffix = originalFilename.substring(originalFilename.lastIndexOf("."));

        //生成uuid并拼接后缀成为新的文件名

        String fileName = UUID.randomUUID().toString() + suffix;
        //创建文件

        String filePath = aliOssUtil.upload(file.getBytes(),fileName);
            return Result.success(filePath);
        } catch (IOException e) {
            log.error("文件上传失败");
        }
    return null;
    }
}

