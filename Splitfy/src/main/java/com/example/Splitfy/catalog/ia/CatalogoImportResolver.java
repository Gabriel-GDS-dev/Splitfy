package com.example.Splitfy.catalog.ia;

/** Pode ser substituido por adaptador para ArtistaImportService/AlbumImportService da Karen. */
public interface CatalogoImportResolver {
    Long artistaLocal(CatalogoExternoClient.AlbumExterno album);
    Long albumLocal(CatalogoExternoClient.AlbumExterno album);
    long resolverOuCriar(CatalogoExternoClient.AlbumExterno album);
}
