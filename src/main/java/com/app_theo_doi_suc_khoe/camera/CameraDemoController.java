package com.app_theo_doi_suc_khoe.camera;

import org.springframework.core.io.ClassPathResource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.io.IOException;

@RestController @RequestMapping("/api/v1/camera-demo")
public class CameraDemoController {
    @GetMapping(produces="text/html;charset=UTF-8")
    ResponseEntity<byte[]> page() throws IOException {return resource("index.html","text/html;charset=UTF-8");}
    @GetMapping(value="/hls.min.js",produces="application/javascript")
    ResponseEntity<byte[]> player() throws IOException {return resource("hls.min.js","application/javascript");}
    private ResponseEntity<byte[]> resource(String name,String type) throws IOException {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.parseMediaType(type))
                .body(new ClassPathResource("camera-demo/"+name).getContentAsByteArray());
    }
}
