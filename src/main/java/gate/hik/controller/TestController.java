package gate.hik.controller;

import lombok.extern.slf4j.Slf4j;
import org.dom4j.Document;
import org.dom4j.DocumentException;
import org.dom4j.Element;
import org.dom4j.io.SAXReader;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

import javax.servlet.http.HttpServletRequest;
import java.io.File;
import java.io.IOException;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;

@Slf4j
@RestController
public class TestController {
    @PostMapping("/test")
    public String test(HttpServletRequest request) {
        log.info("请求到达");
        StringBuilder requestData = new StringBuilder();

        // 获取请求方法、URL等基本信息
        requestData.append("Method: ").append(request.getMethod()).append("\n");
        requestData.append("URL: ").append(request.getRequestURL()).append("\n");

        // 获取请求头部信息
        Enumeration<String> headerNames = request.getHeaderNames();
        if (headerNames != null) {
            requestData.append("Headers: \n");
            while (headerNames.hasMoreElements()) {
                String headerName = headerNames.nextElement();
                String headerValue = request.getHeader(headerName);
                requestData.append(headerName).append(": ").append(headerValue).append("\n");
            }
        }

        // 获取请求参数信息
        requestData.append("Parameters: \n");
        Map<String, String[]> parameterMap = request.getParameterMap();
        for (Map.Entry<String, String[]> entry : parameterMap.entrySet()) {
            String paramName = entry.getKey();
            String[] paramValues = entry.getValue();
            requestData.append(paramName).append(": ").append(String.join(", ", paramValues)).append("\n");
        }

        // 处理多个文件上传
        if (request instanceof MultipartHttpServletRequest) {
            MultipartHttpServletRequest multipartRequest = (MultipartHttpServletRequest) request;
            Map<String, List<MultipartFile>> fileMap = multipartRequest.getMultiFileMap();

            requestData.append("Files Details: \n");
            for (List<MultipartFile> fileList : fileMap.values()) {
                for (MultipartFile file : fileList) {
                    requestData.append("File Name: ").append(file.getOriginalFilename()).append("\n");
                    requestData.append("File Size: ").append(file.getSize()).append(" bytes").append("\n");
                    // 可以将文件保存到指定位置或进行其他处理
                    try {
                        // 示例：保存文件到本地
                        file.transferTo(new File("c:/var/hk-save/" + file.getOriginalFilename()));
                        SAXReader saxReader = new SAXReader();
                        Document read = saxReader.read("c:/var/hk-save/" + file.getOriginalFilename());
                        Element rootElement = read.getRootElement();
                        log.info("上报设备ip：{}", rootElement.element("ipAddress").getText());
                        log.info("车牌：{}", rootElement.element("ANPR").element("licensePlate").getText());
                    } catch (IOException | DocumentException e) {
                        log.error("Error occurred while saving file: {}", e.getMessage());
                    }
                }
            }
        }

        // 使用log.info输出请求数据
        log.info("Request Data: \n{}", requestData.toString());

        return "test";
    }
}
