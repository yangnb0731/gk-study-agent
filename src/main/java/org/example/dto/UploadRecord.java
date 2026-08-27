package org.example.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class UploadRecord {

    private String fileName;

    private String relativePath;

    private String absolutePath;

    private String fileType;

    private long fileSize;

    private long lastModifiedAt;
}
