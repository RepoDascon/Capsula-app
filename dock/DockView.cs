using System;
using System.Collections.Generic;
using System.Windows;
using System.Windows.Controls;

namespace CapsulaDock
{
    /// <summary>
    /// O que um layout montou e o dock precisa atualizar. Cada layout põe nas listas só o que tem;
    /// o dock percorre todas e não precisa saber qual layout está na tela.
    /// </summary>
    public class DockView
    {
        /// <summary>O que vai na janela (já com margem para a sombra).</summary>
        public FrameworkElement Root;
        /// <summary>Peça principal, para a lista da fila abrir ao lado dela.</summary>
        public FrameworkElement Anchor;

        public readonly List<TextBlock> Titles = new List<TextBlock>();
        public readonly List<TextBlock> Subtitles = new List<TextBlock>();
        /// <summary>"Música · Artista" numa linha só.</summary>
        public readonly List<TextBlock> Combined = new List<TextBlock>();
        public readonly List<TextBlock> PlayGlyphs = new List<TextBlock>();
        public readonly List<TextBlock> TimeNow = new List<TextBlock>();
        public readonly List<TextBlock> TimeTotal = new List<TextBlock>();
        public readonly List<Border> Arts = new List<Border>();

        public readonly List<SliderBar> Progress = new List<SliderBar>();
        public readonly List<SliderBar> Volumes = new List<SliderBar>();
        public readonly List<SliderBar> Brights = new List<SliderBar>();
        public readonly List<SliderBar> TorchLevels = new List<SliderBar>();

        // aparecem só quando dá para usar
        public readonly List<UIElement> NeedScroll = new List<UIElement>();
        public readonly List<UIElement> NoScroll = new List<UIElement>();
        public readonly List<UIElement> NeedLock = new List<UIElement>();
        public readonly List<UIElement> NeedShot = new List<UIElement>();
        public readonly List<UIElement> NeedNoise = new List<UIElement>();
        public readonly List<UIElement> NeedBright = new List<UIElement>();
        public readonly List<UIElement> NeedTorchLevel = new List<UIElement>();
        public readonly List<UIElement> NeedQueue = new List<UIElement>();

        /// <summary>Botões que acendem com a lanterna ligada.</summary>
        public readonly List<Border> TorchTiles = new List<Border>();
        /// <summary>Segmentos do modo de ruído, na ordem Desligado, Ambiente, Cancelar.</summary>
        public readonly List<Border[]> NoiseSegs = new List<Border[]>();
        /// <summary>Blocos que trocam o modo de ruído a cada clique (mostram o modo atual).</summary>
        public readonly List<TextBlock> NoiseLabels = new List<TextBlock>();

        /// <summary>Mouse entrou/saiu do dock (a Ilha abre e fecha).</summary>
        public Action<bool> Hover;
        /// <summary>Clicou fora do dock (a Gaveta fecha).</summary>
        public Action Deactivated;
        /// <summary>Lado da tela onde o dock está mudou (Gaveta abre para cima ou para baixo).</summary>
        public Action<bool> PlacedInBottomHalf;
        /// <summary>Popups próprios do layout, fechados ao trocar de layout.</summary>
        public readonly List<System.Windows.Controls.Primitives.Popup> Popups = new List<System.Windows.Controls.Primitives.Popup>();

        public Border AddArt(Border art)
        {
            Arts.Add(art);
            return art;
        }
    }
}
