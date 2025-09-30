package gate.hik.controller;

import lombok.extern.slf4j.Slf4j;
import org.dom4j.Document;
import org.dom4j.DocumentException;
import org.dom4j.Element;
import org.dom4j.io.SAXReader;
import org.dom4j.io.XMLWriter;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

import javax.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.StringWriter;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@RestController
public class LicensePlateForwardController {

    // 目标转发端点 - 请修改为实际的目标URL
    private static final String TARGET_ENDPOINT = "http://127.0.0.1:8088/test";

    // 车牌颜色前缀模式
    private static final Pattern LICENSE_PLATE_COLOR_PATTERN = Pattern.compile("^(蓝|黄|绿|白|黑|红)");

    private final RestTemplate restTemplate = new RestTemplate();

    @PostMapping("/forward")
    public ResponseEntity<String> forwardLicensePlateData(HttpServletRequest request) {
        log.info("车牌数据转发请求到达");

        // 检查是否是文件上传请求
        if (!(request instanceof MultipartHttpServletRequest)) {
            return ResponseEntity.badRequest().body("请上传XML文件");
        }

        MultipartHttpServletRequest multipartRequest = (MultipartHttpServletRequest) request;
        Map<String, List<MultipartFile>> fileMap = multipartRequest.getMultiFileMap();

        for (List<MultipartFile> fileList : fileMap.values()) {
            for (MultipartFile file : fileList) {
                try {
                    if (file.getOriginalFilename() == null ||
                            !file.getOriginalFilename().toLowerCase().endsWith(".xml")) {
                        continue;
                    }

                    log.info("处理文件: {}, 大小: {} bytes", file.getOriginalFilename(), file.getSize());

                    // 使用dom4j解析和处理XML
                    String result = processXmlFile(file);
                    if (result != null) {
                        return ResponseEntity.ok(result);
                    }

                } catch (IOException e) {
                    log.error("处理文件时发生IO错误: {}", e.getMessage(), e);
                    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("文件处理错误: " + e.getMessage());
                } catch (Exception e) {
                    log.error("处理文件时发生未知错误: {}", e.getMessage(), e);
                    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("处理错误: " + e.getMessage());
                }
            }
        }

        return ResponseEntity.badRequest().body("未找到有效的XML文件");
    }

    /**
     * 处理XML文件
     */
    private String processXmlFile(MultipartFile file) throws IOException, DocumentException {
        SAXReader saxReader = new SAXReader();
        Document document = saxReader.read(file.getInputStream());
        Element rootElement = document.getRootElement();

        // 获取设备IP
        String deviceIp = getElementTextByTraversal(rootElement, "ipAddress");

        // 处理车牌号，去掉颜色前缀
        String originalPlate = processLicensePlateByTraversal(rootElement);

        log.info("上报设备IP: {}", deviceIp);
        if (originalPlate != null) {
            log.info("车牌处理完成");
        }

        // 转发处理后的XML
        boolean forwardSuccess = forwardXmlToEndpoint(document);

        if (forwardSuccess) {
            log.info("车牌数据转发成功");
            return "数据转发成功";
        } else {
            log.error("车牌数据转发失败");
            throw new RuntimeException("数据转发失败");
        }
    }

    /**
     * 通过遍历方式获取元素文本内容
     */
    private String getElementTextByTraversal(Element parent, String elementName) {
        if (parent == null) return null;

        for (Iterator<Element> it = parent.elementIterator(); it.hasNext();) {
            Element element = it.next();
            if (elementName.equals(element.getName())) {
                return element.getText();
            }
            // 递归搜索子元素
            String result = getElementTextByTraversal(element, elementName);
            if (result != null) {
                return result;
            }
        }
        return null;
    }

    /**
     * 通过遍历方式处理车牌号
     */
    private String processLicensePlateByTraversal(Element parent) {
        if (parent == null) return null;

        for (Iterator<Element> it = parent.elementIterator(); it.hasNext();) {
            Element element = it.next();

            // 如果找到ANPR元素，在其子元素中查找licensePlate
            if ("ANPR".equals(element.getName())) {
                String result = processLicensePlateInANPR(element);
                if (result != null) {
                    return result;
                }
            } else {
                // 递归搜索子元素
                String result = processLicensePlateByTraversal(element);
                if (result != null) {
                    return result;
                }
            }
        }
        return null;
    }

    /**
     * 在ANPR元素中处理车牌号
     */
    private String processLicensePlateInANPR(Element anprElement) {
        if (anprElement == null) return null;

        for (Iterator<Element> it = anprElement.elementIterator(); it.hasNext();) {
            Element element = it.next();
            if ("licensePlate".equals(element.getName())) {
                String originalPlate = element.getText();
                String processedPlate = removeColorPrefix(originalPlate);
                element.setText(processedPlate);
                log.info("车牌号处理: {} -> {}", originalPlate, processedPlate);
                return originalPlate;
            }
        }
        return null;
    }

    /**
     * 方案二：使用深度优先遍历整个文档
     */
    private void processLicensePlateDFS(Element element) {
        if (element == null) return;

        // 检查当前元素是否是licensePlate
        if ("licensePlate".equals(element.getName())) {
            String originalPlate = element.getText();
            String processedPlate = removeColorPrefix(originalPlate);
            if (!originalPlate.equals(processedPlate)) {
                element.setText(processedPlate);
                log.info("车牌号处理: {} -> {}", originalPlate, processedPlate);
            }
            return; // 找到后直接返回，避免不必要的遍历
        }

        // 递归遍历所有子元素
        for (Iterator<Element> it = element.elementIterator(); it.hasNext();) {
            processLicensePlateDFS(it.next());
        }
    }

    /**
     * 方案三：使用层级遍历特定路径
     */
    private String processLicensePlateByPath(Element root) {
        // 按照已知的XML结构遍历：EventNotificationAlert -> ANPR -> licensePlate
        Element eventAlert = root;
        if (!"EventNotificationAlert".equals(eventAlert.getName())) {
            eventAlert = null;
            // 如果不是根元素，需要查找EventNotificationAlert
            for (Iterator<Element> it = root.elementIterator(); it.hasNext();) {
                Element child = it.next();
                if ("EventNotificationAlert".equals(child.getName())) {
                    eventAlert = child;
                    break;
                }
            }
        }

        if (eventAlert != null) {
            for (Iterator<Element> it = eventAlert.elementIterator(); it.hasNext();) {
                Element element = it.next();
                if ("ANPR".equals(element.getName())) {
                    for (Iterator<Element> anprIt = element.elementIterator(); anprIt.hasNext();) {
                        Element anprElement = anprIt.next();
                        if ("licensePlate".equals(anprElement.getName())) {
                            String originalPlate = anprElement.getText();
                            String processedPlate = removeColorPrefix(originalPlate);
                            anprElement.setText(processedPlate);
                            log.info("车牌号处理: {} -> {}", originalPlate, processedPlate);
                            return originalPlate;
                        }
                    }
                }
            }
        }
        return null;
    }

    /**
     * 去掉车牌颜色前缀
     */
    private String removeColorPrefix(String licensePlate) {
        if (licensePlate == null || licensePlate.isEmpty()) {
            return licensePlate;
        }
        return LICENSE_PLATE_COLOR_PATTERN.matcher(licensePlate).replaceFirst("");
    }

    /**
     * 将XML文档转发到目标端点
     */
    private boolean forwardXmlToEndpoint(Document document) {
        try {
            // 将Document转换为字符串
            StringWriter stringWriter = new StringWriter();
            XMLWriter xmlWriter = new XMLWriter(stringWriter);
            xmlWriter.write(document);
            xmlWriter.close();

            String xmlContent = stringWriter.toString();

            return forwardXmlStringToEndpoint(xmlContent);

        } catch (Exception e) {
            log.error("转换XML文档时发生错误: {}", e.getMessage(), e);
            return false;
        }
    }

    /**
     * 转发XML字符串到目标端点
     */
    private boolean forwardXmlStringToEndpoint(String xmlContent) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_XML);
            headers.add("User-Agent", "LicensePlateForwarder/1.0");

            HttpEntity<String> requestEntity = new HttpEntity<>(xmlContent, headers);

            ResponseEntity<String> response = restTemplate.exchange(
                    TARGET_ENDPOINT,
                    HttpMethod.POST,
                    requestEntity,
                    String.class
            );

            if (response.getStatusCode().is2xxSuccessful()) {
                log.info("转发成功，响应状态: {}", response.getStatusCode());
                return true;
            } else {
                log.error("转发失败，响应状态: {}", response.getStatusCode());
                return false;
            }

        } catch (Exception e) {
            log.error("转发请求时发生错误: {}", e.getMessage(), e);
            return false;
        }
    }

    /**
     * 备用方法：使用字符串正则处理（不依赖dom4j遍历）
     */
    @PostMapping("/forward-regex")
    public ResponseEntity<String> forwardWithRegex(HttpServletRequest request) {
        if (!(request instanceof MultipartHttpServletRequest)) {
            return ResponseEntity.badRequest().body("请上传XML文件");
        }

        MultipartHttpServletRequest multipartRequest = (MultipartHttpServletRequest) request;

        for (MultipartFile file : multipartRequest.getFileMap().values()) {
            try {
                if (file.getOriginalFilename() == null ||
                        !file.getOriginalFilename().toLowerCase().endsWith(".xml")) {
                    continue;
                }

                // 读取XML内容
                String xmlContent = new String(file.getBytes(), "UTF-8");

                // 使用正则表达式处理车牌
                String processedXml = processXmlWithRegex(xmlContent);

                // 转发处理后的XML
                boolean success = forwardXmlStringToEndpoint(processedXml);

                return success ?
                        ResponseEntity.ok("转发成功") :
                        ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("转发失败");

            } catch (IOException e) {
                log.error("处理文件时发生错误: {}", e.getMessage(), e);
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("文件处理错误");
            }
        }

        return ResponseEntity.badRequest().body("未找到XML文件");
    }

    /**
     * 使用正则表达式处理XML中的车牌
     */
    private String processXmlWithRegex(String xmlContent) {
        Pattern pattern = Pattern.compile("<licensePlate>([^<]*)</licensePlate>");
        Matcher matcher = pattern.matcher(xmlContent);
        StringBuffer result = new StringBuffer();

        while (matcher.find()) {
            String originalPlate = matcher.group(1);
            String processedPlate = removeColorPrefix(originalPlate);
            log.info("正则处理车牌: {} -> {}", originalPlate, processedPlate);
            matcher.appendReplacement(result, "<licensePlate>" + processedPlate + "</licensePlate>");
        }
        matcher.appendTail(result);

        return result.toString();
    }
}