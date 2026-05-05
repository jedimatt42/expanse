package com.ti994a.compiler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class CompilerPipelineTest {
    @Test
    void compilesHelloWorldThroughToTifilesAndRawImage() {
        CompilerPipeline.CompilationArtifacts artifacts = new CompilerPipeline().compile(
            "hello.tc",
            "extern int fc_tputs(char* msg); int main(char* args) { fc_tputs(\"hi\\n\"); return 0; }",
            "HELLO"
        );

        assertTrue(artifacts.nativeModule().functions().size() >= 2);
        assertEquals(1, artifacts.nativeModule().imports().size());
        assertEquals("fc_tputs", artifacts.nativeModule().imports().get(0).name());
        assertEquals(0xFCFC, ((artifacts.executableImage().bytes()[0] & 0xFF) << 8) | (artifacts.executableImage().bytes()[1] & 0xFF));
        assertEquals(0x07, artifacts.tifilesProgram()[0] & 0xFF);
        assertEquals("TIFILES", new String(artifacts.tifilesProgram(), 1, 7, StandardCharsets.US_ASCII));
        assertTrue(artifacts.tifilesProgram().length > artifacts.executableImage().bytes().length);
    }
}
