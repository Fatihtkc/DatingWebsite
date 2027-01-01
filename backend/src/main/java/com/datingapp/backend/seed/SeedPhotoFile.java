package com.datingapp.backend.seed;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.web.multipart.MultipartFile;

/**
 * A seed photo handed to the application's own upload service ({@code UserImageService.replaceUserImages}), so it
 * is validated, re-encoded and stored exactly like a member's upload. (Spring's MockMultipartFile is test-only.)
 */
final class SeedPhotoFile implements MultipartFile {

    private final String name;
    private final byte[] bytes;

    SeedPhotoFile(String name, byte[] bytes){
        this.name = name;
        this.bytes = bytes.clone();
    }

    @Override
    public String getName(){
        return "images";
    }

    @Override
    public String getOriginalFilename(){
        return name;
    }

    @Override
    public String getContentType(){
        return name.endsWith(".png") ? "image/png" : "image/jpeg";
    }

    @Override
    public boolean isEmpty(){
        return bytes.length == 0;
    }

    @Override
    public long getSize(){
        return bytes.length;
    }

    @Override
    public byte[] getBytes(){
        return bytes.clone();
    }

    @Override
    public InputStream getInputStream(){
        return new ByteArrayInputStream(bytes);
    }

    @Override
    public void transferTo(java.io.File dest) throws IOException{
        Files.write(dest.toPath(), bytes);
    }

    @Override
    public void transferTo(Path dest) throws IOException{
        Files.write(dest, bytes);
    }
}
