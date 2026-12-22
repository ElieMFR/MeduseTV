// Version TV : le lecteur interne cache la page web, les messages du serveur doivent s'afficher chez lui.
// Le client web les reçoit (même session que le lecteur) et les montre sous la vidéo, là où personne ne les voit.
export class ServerMessagePlugin {
    constructor({ ServerConnections, events }) {
        this.name = 'Server messages';
        this.type = 'input';
        this.id = 'tvservermessages';

        const listen = (apiClient) => apiClient.subscribe(['GeneralCommand'], ({ Data }) => {
            if (Data?.Name !== 'DisplayMessage') return;
            const { Header, Text, TimeoutMs } = Data.Arguments || {};
            window.NativePlayer.showMessage(Header || null, Text || null, Number(TimeoutMs) || 0);
        });
        ServerConnections.getApiClients().forEach(listen);
        events.on(ServerConnections, 'apiclientcreated', (e, apiClient) => listen(apiClient));
    }
}
